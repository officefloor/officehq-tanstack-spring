package net.officefloor.hq.app.person;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimCommentRepository;
import net.officefloor.hq.app.claim.ClaimLine;
import net.officefloor.hq.app.claim.ClaimLineRepository;
import net.officefloor.hq.app.claim.ClaimLog;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statement.Statement;
import net.officefloor.hq.app.statement.StatementBinding;
import net.officefloor.hq.app.statement.StatementBindingRepository;
import net.officefloor.hq.app.statement.StatementRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Transferring a person to another sheet by id (a steward only). They arrive with every grade they
 * were given (and its from-date), their terms, contact and aliases, and their claims with their status,
 * dates, notes, tags, frozen figures and logs. Each claim that had a number takes the next number of the
 * other sheet, in the order the claims were opened (by the sheet's today when each was opened, then as
 * added); each keeps any figure a statement bound it to, and their statements are carried with them
 * (merging, the other counts them with their own, the other's last statement staying theirs, or, having
 * none, becoming the transferred person's last); references, comments and settle batches are not carried. Arriving where a person's name or alias (as names are compared) is
 * already one of theirs, they merge into that person exactly as a merge does: their claims are listed
 * after the other's (in the order they were added), their name and aliases join the other's aliases,
 * and their grades, terms and contact are dropped. They leave this sheet entirely: patron links, pool memberships, watches,
 * holds and closed periods' fixed figures for them are dropped.
 */
@Service
public class PersonTransferService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final RoleService roles;
    private final RollupService rollup;
    private final Audit audit;
    private final ClaimRepository claims;
    private final ClaimService claimService;
    private final ClaimLogRepository logs;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository claimLines;
    private final PersonAliasRepository aliases;
    private final PatronRepository patrons;
    private final PersonWatchRepository watches;
    private final StatementRepository statements;
    private final StatementBindingRepository bindings;
    private final PoolMemberRepository poolMembers;
    private final PeriodRepository periods;
    private final net.officefloor.hq.app.crew.CrewService crews;

    public PersonTransferService(PersonRepository people, SheetService sheets, RoleService roles,
            RollupService rollup, Audit audit, ClaimRepository claims, ClaimService claimService,
            ClaimLogRepository logs, ClaimCommentRepository comments, PersonAliasRepository aliases,
            PatronRepository patrons, PersonWatchRepository watches, StatementRepository statements,
            StatementBindingRepository bindings, PoolMemberRepository poolMembers, PeriodRepository periods,
            ClaimLineRepository claimLines, net.officefloor.hq.app.crew.CrewService crews) {
        this.crews = crews;
        this.claimLines = claimLines;
        this.people = people;
        this.sheets = sheets;
        this.roles = roles;
        this.rollup = rollup;
        this.audit = audit;
        this.claims = claims;
        this.claimService = claimService;
        this.logs = logs;
        this.comments = comments;
        this.aliases = aliases;
        this.patrons = patrons;
        this.watches = watches;
        this.statements = statements;
        this.bindings = bindings;
        this.poolMembers = poolMembers;
        this.periods = periods;
    }

    /** Transfers the person to the other sheet and returns them as they are there. Refuses (409) anyone
     *  but a steward of this sheet, a retired person, this sheet's own id, an archived other sheet, and
     *  a name or alias of theirs naming more than one person (or a retired one) on the other sheet, or
     *  anyone elsewhere in its tree, and (when not merging) a contact of theirs already there; a refusal
     *  writes nothing. Merging, it returns the person they merged into. */
    @Transactional
    public Person transfer(String sheetId, String user, long id, String toSheetId) {
        String to = toSheetId == null ? "" : toSheetId.strip();
        if (!roles.isSteward(sheetId, user)) {
            throw conflict("only a steward may transfer a person");
        }
        if (to.isEmpty() || !to.matches("[A-Za-z0-9_.-]{1,100}")) {
            throw conflict("no such sheet");
        }
        if (to.equals(sheetId)) {
            throw conflict("a person cannot be transferred to their own sheet");
        }
        if (roles.isArchived(to)) {
            throw conflict("the other sheet is archived");
        }
        // Both sheet rows are locked, in id order, so two transfers cannot deadlock.
        Sheet target;
        if (sheetId.compareTo(to) < 0) {
            sheets.lock(sheetId, user);
            target = sheets.lock(to, user);
        } else {
            target = sheets.lock(to, user);
            sheets.lock(sheetId, user);
        }
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (person.isRetired()) {
            throw conflict("a retired person cannot be transferred");
        }
        Long personId = person.getId();
        List<PersonAlias> own = aliases.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(a -> a.getPersonId().equals(personId)).toList();
        List<String> names = new ArrayList<>();
        names.add(person.getName());
        own.forEach(a -> names.add(a.getAlias()));
        java.util.Set<String> tree = new java.util.HashSet<>(sheets.tree(to));
        tree.remove(sheetId);
        // A name or alias already on the other sheet names the person they merge into; it must name
        // just one person there, not retired, and never anyone elsewhere in the other sheet's tree.
        Person match = null;
        for (String name : names) {
            String text = name.strip();
            if (!tree.isEmpty() && (people.existsBySheetIdInAndNameIgnoreCase(tree, text)
                    || aliases.existsBySheetIdInAndAliasIgnoreCase(tree, text))) {
                throw conflict("name already in use on the other sheet");
            }
            Person found = people.findFirstBySheetIdAndNameIgnoreCase(to, text)
                    .or(() -> aliases.findFirstBySheetIdAndAliasIgnoreCase(to, text)
                            .flatMap(a -> people.findByIdAndSheetId(a.getPersonId(), to)))
                    .orElse(null);
            if (found == null) {
                continue;
            }
            if (match != null && !match.getId().equals(found.getId())) {
                throw conflict("name already in use on the other sheet");
            }
            match = found;
        }
        if (match != null && match.isRetired()) {
            throw conflict("a retired person cannot be merged");
        }
        if (match == null && person.getContact() != null
                && people.existsBySheetIdAndContact(to, person.getContact())) {
            throw conflict("contact already in use on the other sheet");
        }

        if (crews.leadsCrew(sheetId, personId)) {
            throw conflict("a crew's lead cannot be transferred");
        }

        RollupService.Snapshot beforeHere = rollup.snapshot(sheetId);
        RollupService.Snapshot beforeThere = rollup.snapshot(to);

        // Links on this sheet are dropped: patrons either way, pool memberships, watches.
        patrons.deleteAll(patrons.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(p -> p.getPersonId().equals(personId) || p.getPatronId().equals(personId)).toList());
        patrons.flush();
        poolMembers.deleteAll(poolMembers.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(m -> personId.equals(m.getPersonId())).toList());
        poolMembers.flush();
        crews.dropMemberships(sheetId, personId);
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(personId));
        watches.flush();
        for (Period period : periods.findBySheetIdOrderByFromDateAsc(sheetId)) {
            Map<Long, BigDecimal> totals = period.getPersonTotals();
            totals.remove(personId);
            period.getPersonCarried().remove(personId);
            period.getPersonOpening().remove(personId);
        }
        periods.flush();

        // The claims: the order they were opened decides their new numbers.
        List<Claim> moving = new ArrayList<>(claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId));
        Map<Long, LocalDate> openedOn = new HashMap<>();
        for (Claim claim : moving) {
            List<ClaimLog> lines = logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId());
            LocalDate opened = lines.stream().filter(l -> l.getStatus() == ClaimStatus.OPEN)
                    .map(ClaimLog::getChangedOn).findFirst()
                    .orElse(lines.stream().filter(l -> l.getStatus() != ClaimStatus.DRAFT)
                            .map(ClaimLog::getChangedOn).findFirst().orElse(claim.getDate()));
            openedOn.put(claim.getId(), opened);
        }
        Map<Long, String> oldNumbers = new HashMap<>();
        moving.forEach(c -> oldNumbers.put(c.getId(), c.getNumber()));
        Set<Long> claimIds = moving.stream().map(Claim::getId).collect(Collectors.toSet());
        if (!claimIds.isEmpty()) {
            comments.deleteAll(comments.findBySheetIdOrderByIdAsc(sheetId).stream()
                    .filter(c -> claimIds.contains(c.getClaimId())).toList());
            comments.flush();
        }

        // Listed on the other sheet after its own claims: in the order they were listed here, or (merging,
        // as a merge does) in the order they were added, each the other person's newest so far.
        if (match != null) {
            moving.sort(Comparator.comparing(Claim::getId));
        } else {
            moving.sort(Comparator.comparing(Claim::getListOrder).thenComparing(Claim::getId));
        }
        long order = claims.maxListOrder(to);
        for (Claim claim : moving) {
            claim.moveToSheet(to);
            claim.setListOrder(++order);
            if (match != null) {
                claim.setPersonId(match.getId());
            }
        }
        claims.saveAllAndFlush(moving);
        if (!claimIds.isEmpty()) {
            logs.moveToSheet(claimIds, to);
            // A claim's lines go with it.
            List<ClaimLine> moved = claimLines.findBySheetIdOrderByIdAsc(sheetId).stream()
                    .filter(l -> claimIds.contains(l.getClaimId())).toList();
            moved.forEach(l -> l.setSheetId(to));
            claimLines.saveAllAndFlush(moved);
        }

        // Statements are carried (merging, as the other's carried statements); the claims they bind stay
        // bound. Merging, the other's binding now takes in the claims that arrived bound.
        List<Statement> carried = statements.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId);
        boolean merging = match != null;
        Long receiverId = merging ? match.getId() : personId;
        carried.forEach(st -> st.carryTo(to, receiverId, merging));
        statements.saveAllAndFlush(carried);
        List<StatementBinding> made = bindings.findBySheetIdAndPersonId(sheetId, personId);
        if (match == null) {
            made.forEach(b -> b.moveToSheet(to));
            bindings.saveAllAndFlush(made);
        } else {
            bindings.deleteAll(made);
            bindings.flush();
            if (!carried.isEmpty() || moving.stream().anyMatch(Claim::isStated)) {
                bindings.saveAndFlush(StatementBinding.ofNow(to, receiverId, target.getToday(),
                        claims.findBySheetIdAndPersonIdOrderByIdDesc(to, receiverId)));
            }
        }

        if (match == null) {
            // The person moves, with their grades, terms, contact and aliases.
            person.moveToSheet(to);
            person.setTransferredOn(target.getToday());
            claimService.recordTagsOn(to, person.getTags());
            person.setPosition(people.maxPosition(to) + 1);
            people.saveAndFlush(person);
            for (PersonAlias a : own) {
                a.setSheetId(to);
            }
            aliases.saveAllAndFlush(own);
        } else {
            // Merging, as a merge does: their name and aliases join the other's aliases (one written
            // exactly as a name or alias already there is not repeated); their grades, terms, contact and
            // holds are dropped, and they leave this sheet.
            Long intoId = match.getId();
            Set<String> taken = new java.util.HashSet<>();
            people.findBySheetIdOrderByPositionAscIdAsc(to).forEach(p -> taken.add(p.getName().strip()));
            aliases.findBySheetIdOrderByIdAsc(to).forEach(a -> taken.add(a.getAlias().strip()));
            List<PersonAlias> joined = new ArrayList<>();
            List<PersonAlias> left = new ArrayList<>();
            for (PersonAlias a : own) {
                if (taken.add(a.getAlias().strip())) {
                    a.setSheetId(to);
                    a.setPersonId(intoId);
                    joined.add(a);
                } else {
                    left.add(a);
                }
            }
            aliases.deleteAll(left);
            aliases.flush();
            aliases.saveAllAndFlush(joined);
            people.delete(person);
            people.flush();
            if (taken.add(person.getName().strip())) {
                aliases.saveAndFlush(new PersonAlias(to, intoId, person.getName().strip()));
            }
        }

        // Numbered claims take the other sheet's next numbers, in the order they were opened.
        List<Claim> numbered = new ArrayList<>(moving.stream().filter(c -> oldNumbers.get(c.getId()) != null).toList());
        numbered.sort(Comparator.comparing((Claim c) -> openedOn.get(c.getId())).thenComparing(Claim::getId));
        Map<String, String> renumbered = new HashMap<>();
        for (Claim claim : numbered) {
            String fresh = claimService.nextNumberOn(target, user, claim.getDueBy());
            renumbered.put(oldNumbers.get(claim.getId()), fresh);
            claim.setNumber(fresh);
            claims.saveAndFlush(claim);
        }
        // A correction, or a split, names its claim by the new number.
        for (Claim claim : moving) {
            if (claim.getCorrects() != null) {
                claim.setCorrects(renumbered.getOrDefault(claim.getCorrects(), claim.getCorrects()));
            }
            if (claim.getSplitFrom() != null) {
                claim.setSplitFrom(renumbered.getOrDefault(claim.getSplitFrom(), claim.getSplitFrom()));
            }
            claimService.recordTagsOn(to, claim.getTags());
        }
        claims.saveAllAndFlush(moving);

        audit.recordChange("PERSON_TRANSFERRED sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " to=" + to);
        rollup.recordMoves(sheetId, user, beforeHere);
        audit.recordChange("PERSON_TRANSFERRED sheet=" + to + " by=" + user
                + " name=" + person.getName() + " from=" + sheetId);
        if (match != null) {
            audit.recordChange("PERSON_MERGED sheet=" + to + " by=" + user
                    + " from=" + person.getName() + " into=" + match.getName());
        }
        rollup.recordMoves(to, user, beforeThere);
        return match != null ? match : person;
    }

    /** Undoes the person's transfer to this sheet: a steward of this sheet only, on the same sheet-today
     *  they arrived, and only a person who arrived by transfer (409 otherwise, writing nothing). They are
     *  transferred back to the sheet they came from exactly as a transfer does, then this sheet records
     *  PERSON_TRANSFER_UNDONE and the figures it moved. */
    @Transactional
    public Person undo(String sheetId, String user, long id) {
        if (!roles.isSteward(sheetId, user)) {
            throw conflict("only a steward may undo a transfer");
        }
        Sheet here = sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String from = person.getTransferredFrom();
        if (from == null || person.getTransferredOn() == null) {
            throw conflict("the person did not arrive by transfer");
        }
        if (!person.getTransferredOn().equals(here.getToday())) {
            throw conflict("a transfer can only be undone on the day it arrived");
        }
        String name = person.getName();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person back = transfer(sheetId, user, id, from);
        audit.recordChange("PERSON_TRANSFER_UNDONE sheet=" + sheetId + " by=" + user
                + " name=" + name + " to=" + from);
        rollup.recordMoves(sheetId, user, before);
        return back;
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
