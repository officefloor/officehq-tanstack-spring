package net.officefloor.hq.app.people;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.asof.AsOfService;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimCommentRepository;
import net.officefloor.hq.app.claims.ClaimLineRepository;
import net.officefloor.hq.app.claims.ClaimLogEntry;
import net.officefloor.hq.app.claims.ClaimLogRepository;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.periods.PeriodPersonTotalRepository;
import net.officefloor.hq.app.crews.CrewService;
import net.officefloor.hq.app.plans.Plan;
import net.officefloor.hq.app.plans.PlanClaim;
import net.officefloor.hq.app.plans.PlanClaimRepository;
import net.officefloor.hq.app.plans.PlanRepository;
import net.officefloor.hq.app.pools.PoolMemberRepository;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statements.StatementService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A steward transfers a person to another sheet (by id). The person arrives there with every grade
 * they were given (and its from-date), their terms, contact, aliases and tags, and their claims
 * with their status, dates, notes, frozen figures, logs and comments. Each claim that had a number
 * takes the other sheet's next one, in the order the claims were opened (by the sheet's today when
 * each was opened, then by the order they were added); any figure a statement bound is kept, their
 * statements go with them (merged: they join the other person's, the count is the two added and the
 * other's last statement stays the last, or, having none, theirs becomes it) and references are not carried. When the other sheet already has a
 * person with the person's name or one of their aliases (compared as names are), the person is
 * merged into them there as a merge does: the claims are listed after theirs, the name and aliases
 * join theirs, the contact is dropped. The person leaves this sheet
 * entirely: their patron links, pool memberships, fixed period totals, holds and
 * watches are dropped. Not a steward: 403; no other sheet given: 400; this sheet's own id, names
 * belonging to different people there, a name or alias used elsewhere in its tree, or (not merging)
 * a contact already there: 409; the person, or the one merged into, retired: 422; the other sheet
 * archived: 423.
 */
@Service
public class TransferService {

    private final PersonRepository people;
    private final PersonAliasRepository aliases;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final ClaimRepository claims;
    private final ClaimLogRepository log;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository claimLines;
    private final ClaimService claimService;
    private final StatementService statementService;
    private final PoolMemberRepository poolMembers;
    private final PeriodPersonTotalRepository periodTotals;
    private final net.officefloor.hq.app.periods.OpeningBalanceRepository openings;
    private final SheetService sheets;
    private final AccessService access;
    private final Rollup rollup;
    private final Audit audit;
    private final AsOfService asOf;
    private final PersonService personService;
    private final CrewService crews;
    private final PlanRepository plans;
    private final PlanClaimRepository planClaims;

    public TransferService(PersonRepository people, PersonAliasRepository aliases, PersonPatronRepository patrons,
            PersonWatchRepository watches, ClaimRepository claims, ClaimLogRepository log,
            ClaimCommentRepository comments, ClaimLineRepository claimLines, ClaimService claimService, StatementService statementService,
            PoolMemberRepository poolMembers, PeriodPersonTotalRepository periodTotals,
            net.officefloor.hq.app.periods.OpeningBalanceRepository openings, SheetService sheets,
            AccessService access, Rollup rollup, Audit audit, AsOfService asOf, PersonService personService,
            CrewService crews, PlanRepository plans, PlanClaimRepository planClaims) {
        this.crews = crews;
        this.plans = plans;
        this.planClaims = planClaims;
        this.personService = personService;
        this.asOf = asOf;
        this.people = people;
        this.aliases = aliases;
        this.patrons = patrons;
        this.watches = watches;
        this.claims = claims;
        this.log = log;
        this.comments = comments;
        this.claimLines = claimLines;
        this.claimService = claimService;
        this.statementService = statementService;
        this.poolMembers = poolMembers;
        this.periodTotals = periodTotals;
        this.openings = openings;
        this.sheets = sheets;
        this.access = access;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** Transfers the person to the other sheet; returns them as they arrived there. */
    @Transactional
    public Person transfer(String sheetId, String user, long personId, String toSheetText) {
        access.refuseUnlessSteward(sheetId, user, "transfer people");
        Person from = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String toSheet = toSheetText == null ? "" : toSheetText.strip();
        if (toSheet.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name the sheet to transfer to");
        }
        if (toSheet.equals(sheetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person is already on this sheet");
        }
        if (from.isRetired()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "a retired person cannot be transferred");
        }
        // the other sheet is made when never loaded, and changed one change at a time
        sheets.lock(toSheet);
        if (sheets.isArchived(toSheet)) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "the other sheet is archived");
        }
        Long fromId = from.getId();
        String name = from.getName();
        List<PersonAlias> theirAliases = aliases.findByPersonId(fromId);

        // a name or alias already on the other sheet names the person they merge into there
        Set<String> keys = new HashSet<>();
        keys.add(from.getNameKey());
        theirAliases.forEach(a -> keys.add(a.getAliasKey()));
        Person into = null;
        for (String key : keys) {
            Optional<Long> match = people.findBySheetIdAndNameKey(toSheet, key).map(Person::getId)
                    .or(() -> aliases.findBySheetIdAndAliasKey(toSheet, key).map(PersonAlias::getPersonId));
            if (match.isEmpty()) {
                continue;
            }
            if (into != null && !into.getId().equals(match.get())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "those names belong to different people on the other sheet");
            }
            if (into == null) {
                into = people.lockByIdAndSheetId(match.get(), toSheet)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                                "that name is already on the other sheet"));
            }
        }
        if (into != null && into.isRetired()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "a retired person cannot be merged");
        }
        Long intoId = into == null ? null : into.getId();
        // a name or alias used elsewhere in the other sheet's tree refuses the transfer
        for (String key : keys) {
            if (personService.usedInTree(toSheet, key, fromId, intoId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "that name is already on the other sheet");
            }
        }
        // a merged person's contact is dropped; otherwise a contact already there refuses it
        if (into == null && from.getContact() != null
                && people.findBySheetIdAndContact(toSheet, from.getContact()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that contact is already on the other sheet");
        }

        Rollup.Snapshot beforeHere = rollup.snapshot(sheetId);
        Rollup.Snapshot beforeThere = rollup.snapshot(toSheet);
        LocalDate todayThere = sheets.today(toSheet);

        Person arrived;
        if (into == null) {
            // the person arrives on the other sheet, with their aliases
            Person arriving = from.arrivingOn(toSheet, todayThere);
            // they go to the end of the other sheet's list
            arriving.setPosition(people.maxPosition(toSheet) + 1);
            arrived = people.saveAndFlush(arriving);
            personService.keepTags(toSheet, arrived);
            for (PersonAlias a : theirAliases) {
                aliases.save(new PersonAlias(toSheet, arrived.getId(), a.getAlias()));
            }
        } else {
            // merged into the person already there: their name and aliases become that person's
            arrived = into;
        }

        // their claims follow, listed there after its own in the order they were listed here
        List<Claim> theirs = new ArrayList<>(claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, fromId));
        theirs.sort(Comparator.comparingLong(Claim::getListed).thenComparing(Claim::getId));
        Map<Long, List<ClaimLogEntry>> lines = new HashMap<>();
        for (ClaimLogEntry e : log.findBySheetIdOrderByIdAsc(sheetId)) {
            lines.computeIfAbsent(e.getClaimId(), id -> new ArrayList<>()).add(e);
        }
        List<Claim> numbered = new ArrayList<>();
        Map<Long, LocalDate> openedOn = new HashMap<>();
        long listed = claims.lastListed(toSheet);
        for (Claim claim : theirs) {
            if (claim.getNumber() != null) {
                numbered.add(claim);
                openedOn.put(claim.getId(), ClaimLogEntry.openedOn(claim, lines.getOrDefault(claim.getId(), List.of())));
                // the number it had here is never given here again
                claimService.retireLeaving(sheetId, claim);
            }
            claim.transferTo(toSheet, arrived.getId());
            claim.setListed(++listed);
            claims.save(claim);
            claimService.keepTags(toSheet, claim);
        }
        claims.flush();
        numbered.sort(Comparator.comparing((Claim c) -> openedOn.get(c.getId())).thenComparing(Claim::getId));
        for (Claim claim : numbered) {
            claimService.numberArrived(toSheet, claim);
            claims.saveAndFlush(claim);
        }

        // their plans go with them, with the record of the claims each made
        Set<Long> planIds = new HashSet<>();
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            if (fromId.equals(plan.getPersonId())) {
                plan.transferTo(toSheet, arrived.getId());
                plans.save(plan);
                planIds.add(plan.getId());
            }
        }
        for (PlanClaim pc : planClaims.findBySheetId(sheetId)) {
            if (planIds.contains(pc.getPlanId())) {
                pc.transferTo(toSheet);
                planClaims.save(pc);
            }
        }
        plans.flush();
        planClaims.flush();

        // their statements go with them
        statementService.carryOver(sheetId, fromId, toSheet, arrived.getId());

        // the person leaves this sheet entirely
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(fromId));
        patrons.deleteAll(patrons.findBySheetId(sheetId).stream()
                .filter(l -> fromId.equals(l.getPersonId()) || fromId.equals(l.getPatronId())).toList());
        poolMembers.deleteAll(poolMembers.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(m -> fromId.equals(m.getPersonId())).toList());
        periodTotals.deleteAll(periodTotals.findAll().stream()
                .filter(t -> fromId.equals(t.getPersonId())).toList());
        crews.personLeaves(sheetId, fromId);
        openings.deleteAll(openings.findByPersonId(fromId));
        openings.flush();
        aliases.deleteAll(theirAliases);
        aliases.flush();
        people.delete(from);
        people.flush();

        // their claims' logs, comments and lines go with them
        List<Long> claimIds = theirs.stream().map(Claim::getId).toList();
        if (!claimIds.isEmpty()) {
            log.moveToSheet(toSheet, claimIds);
            comments.moveToSheet(toSheet, claimIds);
            claimLines.moveToSheet(toSheet, claimIds);
        }
        if (into != null) {
            aliases.save(new PersonAlias(toSheet, intoId, name));
            for (PersonAlias a : theirAliases) {
                aliases.save(new PersonAlias(toSheet, intoId, a.getAlias()));
            }
            aliases.flush();
        }

        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + sheetId + " by=" + user + " name=" + name
                + " to=" + toSheet);
        rollup.recordChanges(sheetId, user, beforeHere);
        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + toSheet + " by=" + user + " name=" + name
                + " from=" + sheetId);
        if (into != null) {
            audit.recordOnCommit("PERSON_MERGED sheet=" + toSheet + " by=" + user
                    + " from=" + name + " into=" + into.getName());
        }
        rollup.recordChanges(toSheet, user, beforeThere);
        // the other sheet changed too: its state is kept for its as-of view (this sheet's is kept
        // by the request that asked for the change)
        asOf.record(toSheet);
        return people.findById(arrived.getId()).orElseThrow();
    }

    /**
     * A steward undoes the transfer that brought the person to this sheet, on the same sheet-today
     * they arrived: they are transferred back to the sheet they came from exactly as a transfer
     * would, then PERSON_TRANSFER_UNDONE is written here. Not a steward: 403; a person who did not
     * arrive by transfer, or arrived on another day: 409; anything the transfer refuses as it would.
     */
    @Transactional
    public void undo(String sheetId, String user, long personId) {
        access.refuseUnlessSteward(sheetId, user, "undo transfers");
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String origin = person.getOriginSheetId();
        if (origin == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person did not arrive by a transfer");
        }
        LocalDate today = sheets.today(sheetId);
        if (person.getAddedOn() == null || !person.getAddedOn().equals(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a transfer can only be undone on the day the person arrived");
        }
        String name = person.getName();
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        transfer(sheetId, user, personId, origin);
        audit.recordOnCommit("PERSON_TRANSFER_UNDONE sheet=" + sheetId + " by=" + user + " name=" + name
                + " to=" + origin);
        rollup.recordChanges(sheetId, user, before);
    }
}
