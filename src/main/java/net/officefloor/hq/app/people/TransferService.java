package net.officefloor.hq.app.people;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.asof.AsOfService;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimCommentRepository;
import net.officefloor.hq.app.claims.ClaimLogEntry;
import net.officefloor.hq.app.claims.ClaimLogRepository;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.periods.PeriodPersonTotalRepository;
import net.officefloor.hq.app.pools.PoolMemberRepository;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statements.StatementRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A steward transfers a person to another sheet (by id). The person arrives there with every grade
 * they were given (and its from-date), their terms, contact, aliases and tags, and their claims
 * with their status, dates, notes, frozen figures, logs and comments. Each claim that had a number
 * takes the other sheet's next one, in the order the claims were opened (by the sheet's today when
 * each was opened, then by the order they were added); any figure a statement bound is lost, the
 * statement count starts at 0 and references are not carried. The person leaves this sheet
 * entirely: their patron links, pool memberships, statements, fixed period totals, holds and
 * watches are dropped. Not a steward: 403; no other sheet given: 400; this sheet's own id, or a
 * name, alias or contact already on the other sheet: 409; the person retired: 422; the other sheet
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
    private final ClaimService claimService;
    private final StatementRepository statements;
    private final PoolMemberRepository poolMembers;
    private final PeriodPersonTotalRepository periodTotals;
    private final SheetService sheets;
    private final AccessService access;
    private final Rollup rollup;
    private final Audit audit;
    private final AsOfService asOf;
    private final PersonService personService;

    public TransferService(PersonRepository people, PersonAliasRepository aliases, PersonPatronRepository patrons,
            PersonWatchRepository watches, ClaimRepository claims, ClaimLogRepository log,
            ClaimCommentRepository comments, ClaimService claimService, StatementRepository statements,
            PoolMemberRepository poolMembers, PeriodPersonTotalRepository periodTotals, SheetService sheets,
            AccessService access, Rollup rollup, Audit audit, AsOfService asOf, PersonService personService) {
        this.personService = personService;
        this.asOf = asOf;
        this.people = people;
        this.aliases = aliases;
        this.patrons = patrons;
        this.watches = watches;
        this.claims = claims;
        this.log = log;
        this.comments = comments;
        this.claimService = claimService;
        this.statements = statements;
        this.poolMembers = poolMembers;
        this.periodTotals = periodTotals;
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

        // a name, alias or contact already on the other sheet refuses the transfer
        Set<String> keys = new HashSet<>();
        keys.add(from.getNameKey());
        theirAliases.forEach(a -> keys.add(a.getAliasKey()));
        for (String key : keys) {
            if (people.findBySheetIdAndNameKey(toSheet, key).isPresent()
                    || aliases.findBySheetIdAndAliasKey(toSheet, key).isPresent()
                    || personService.usedInTree(toSheet, key, fromId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "that name is already on the other sheet");
            }
        }
        if (from.getContact() != null && people.findBySheetIdAndContact(toSheet, from.getContact()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that contact is already on the other sheet");
        }

        Rollup.Snapshot beforeHere = rollup.snapshot(sheetId);
        Rollup.Snapshot beforeThere = rollup.snapshot(toSheet);
        LocalDate todayThere = sheets.today(toSheet);

        // the person arrives on the other sheet, with their aliases
        Person arriving = from.arrivingOn(toSheet, todayThere);
        // they go to the end of the other sheet's list
        arriving.setPosition(people.maxPosition(toSheet) + 1);
        Person arrived = people.saveAndFlush(arriving);
        for (PersonAlias a : theirAliases) {
            aliases.save(new PersonAlias(toSheet, arrived.getId(), a.getAlias()));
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
                openedOn.put(claim.getId(), openedOn(claim, lines.getOrDefault(claim.getId(), List.of())));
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

        // the person leaves this sheet entirely
        statements.deleteAll(statements.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(s -> fromId.equals(s.getPersonId())).toList());
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(fromId));
        patrons.deleteAll(patrons.findBySheetId(sheetId).stream()
                .filter(l -> fromId.equals(l.getPersonId()) || fromId.equals(l.getPatronId())).toList());
        poolMembers.deleteAll(poolMembers.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(m -> fromId.equals(m.getPersonId())).toList());
        periodTotals.deleteAll(periodTotals.findAll().stream()
                .filter(t -> fromId.equals(t.getPersonId())).toList());
        aliases.deleteAll(theirAliases);
        aliases.flush();
        people.delete(from);
        people.flush();

        // their claims' logs and comments go with them
        List<Long> claimIds = theirs.stream().map(Claim::getId).toList();
        if (!claimIds.isEmpty()) {
            log.moveToSheet(toSheet, claimIds);
            comments.moveToSheet(toSheet, claimIds);
        }

        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + sheetId + " by=" + user + " name=" + name
                + " to=" + toSheet);
        rollup.recordChanges(sheetId, user, beforeHere);
        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + toSheet + " by=" + user + " name=" + name
                + " from=" + sheetId);
        rollup.recordChanges(toSheet, user, beforeThere);
        // the other sheet changed too: its state is kept for its as-of view (this sheet's is kept
        // by the request that asked for the change)
        asOf.record(toSheet);
        return people.findById(arrived.getId()).orElseThrow();
    }

    /** The sheet's today when the claim was opened, by its log; its date when the log does not say. */
    private static LocalDate openedOn(Claim claim, List<ClaimLogEntry> lines) {
        for (ClaimLogEntry e : lines) {
            if (e.getStatus() != ClaimStatus.DRAFT && e.getStatus() != ClaimStatus.VOID
                    && e.getStatus() != ClaimStatus.DELETED) {
                return e.getOn();
            }
        }
        return lines.isEmpty() ? claim.getDate() : lines.get(0).getOn();
    }
}
