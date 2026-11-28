package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimCommentRepository;
import net.officefloor.hq.app.claim.ClaimLine;
import net.officefloor.hq.app.claim.ClaimLineRepository;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statement.StatementRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A steward transfers a person to another sheet by its id: the person arrives there with their
 * grades, terms, contact, aliases and claims (with their tags and logs), and leaves this sheet
 * entirely.
 */
@Service
public class PersonTransferService {

    private final PersonRepository people;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final PersonSnapshotRepository snapshots;
    private final ClaimRepository claims;
    private final ClaimLogRepository logs;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final ClaimService claimService;
    private final StatementRepository statements;
    private final PoolMemberRepository poolMembers;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final PeriodRepository periods;
    private final SheetService sheets;
    private final RoleService roles;
    private final RollupService rollup;
    private final Audit audit;

    public PersonTransferService(PersonRepository people, PersonPatronRepository patrons,
            PersonWatchRepository watches, PersonSnapshotRepository snapshots, ClaimRepository claims, ClaimLogRepository logs,
            ClaimCommentRepository comments, ClaimLineRepository lines, ClaimService claimService, StatementRepository statements,
            PoolMemberRepository poolMembers, CrewRepository crews, CrewMemberRepository crewMembers, PeriodRepository periods, SheetService sheets, RoleService roles,
            RollupService rollup, Audit audit) {
        this.people = people;
        this.patrons = patrons;
        this.watches = watches;
        this.snapshots = snapshots;
        this.claims = claims;
        this.logs = logs;
        this.comments = comments;
        this.lines = lines;
        this.claimService = claimService;
        this.statements = statements;
        this.poolMembers = poolMembers;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.periods = periods;
        this.sheets = sheets;
        this.roles = roles;
        this.rollup = rollup;
        this.audit = audit;
    }

    /**
     * Transfer a person to another sheet. They arrive with every grade they were given (and its
     * from-date), their terms, contact and aliases, and their claims with their status, dates, notes,
     * frozen figures, bound figures, tags and logs; each claim that had a number takes the next number of the other
     * sheet, in the order the claims were opened (by the sheet's today when each was opened, then by
     * the order they were added). Their statements go with them (a receiving person's count becoming
     * their own plus these, their last statement staying their own) and references are not carried.
     * They leave this sheet entirely: their patron links, pool memberships, crew memberships, watches and
     * holds are dropped, and the crews they lead are left with no lead. Refused (409) for a user who is not a
     * steward, a retired person, this sheet's own id (or none), an archived other sheet, and a name,
     * alias or contact already on the other sheet. A person on the other sheet with the same name
     * or alias (as names are compared) is not a refusal: the arriving person is merged into them, as a
     * merge does (claims listed after theirs, names joining their aliases, bound figures and statements kept, contact
     * and grades dropped); refused when more than one person there matches or the one matching is
     * retired.
     */
    @Transactional
    public void transfer(String sheetId, Long id, String toSheet, String by) {
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward transfers people");
        }
        Person from = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (from.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a retired person cannot be transferred");
        }
        String to = toSheet == null ? "" : toSheet.trim();
        if (to.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "name the sheet to transfer to");
        }
        if (to.equals(sheetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person is already on this sheet");
        }
        if (sheets.isArchived(to)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the other sheet is archived");
        }
        List<String> names = new ArrayList<>();
        names.add(from.getName());
        names.addAll(from.getAliases());
        // a person on the other sheet with the same name or alias (as names are compared): the arriving
        // person is merged into them
        Person into = null;
        java.util.Set<String> keys = new java.util.HashSet<>();
        names.forEach(n -> keys.add(PersonService.key(n)));
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(to)) {
            boolean same = keys.contains(PersonService.key(p.getName()))
                    || p.getAliases().stream().anyMatch(a -> keys.contains(PersonService.key(a)));
            if (!same) {
                continue;
            }
            if (into != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "more than one person on the other sheet has the person's names");
            }
            into = p;
        }
        if (into != null && into.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a retired person cannot be merged");
        }
        // nor any name or alias used on another sheet of the other sheet's tree (the person themselves,
        // who leave this sheet, and the person they merge into, aside)
        java.util.List<String> tree = new ArrayList<>(sheets.tree(to));
        if (into != null) {
            tree.remove(to);
        } else {
            for (String name : names) {
                if (people.existsBySheetIdAndNameIgnoreCase(to, name) || people.aliasInUse(to, name, null)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, name + " is already on the other sheet");
                }
            }
        }
        java.util.Set<String> used = people.namesAndAliasesOn(tree, from.getId());
        for (String name : names) {
            if (used.contains(PersonService.key(name))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, name + " is already used in the other sheet's tree");
            }
        }
        if (into == null && from.getContact() != null && people.existsBySheetIdAndContact(to, from.getContact())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the contact is already on the other sheet");
        }

        sheets.load(to);
        RollupService.Snapshot beforeHere = rollup.snapshot(sheetId);
        RollupService.Snapshot beforeThere = rollup.snapshot(to);

        // the person arrives on the other sheet, or is merged there into the person with their name
        Person arrived;
        if (into == null) {
            Person newcomer = from.copyTo(to);
            newcomer.setArrivedOn(sheets.today(to));
            newcomer.setPosition(people.nextPosition(to));
            arrived = people.saveAndFlush(newcomer);
            claimService.useTags(to, arrived.getTags());
        } else {
            arrived = into;
        }
        Long top = into == null ? null : claims.maxListRank(to);
        long rank = top == null ? 0 : top;

        // their claims, in the order they were added, each with its log
        List<Claim> moving = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, from.getId()).stream()
                .sorted(Comparator.comparing(Claim::getId)).toList();
        Map<Long, List<ClaimLogEntry>> logOf = new HashMap<>();
        for (Claim c : moving) {
            logOf.put(c.getId(), logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
        }
        Map<Long, Claim> copyOf = new HashMap<>();
        for (Claim c : moving) {
            Claim moved = c.copyTo(to, arrived.getId());
            if (into != null) {
                // listed after the other's claims, in the order they were added
                moved.moveTo(arrived.getId(), ++rank);
            }
            // a figure a statement bound goes with the claim
            if (c.isStated()) {
                moved.bind(c.getStatedDue());
            }
            Claim copy = claims.saveAndFlush(moved);
            copyOf.put(c.getId(), copy);
            for (ClaimLogEntry e : logOf.get(c.getId())) {
                logs.save(e.copyTo(to, copy.getId()));
            }
            // its lines go with it: its amount is their total
            for (ClaimLine l : lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId())) {
                lines.save(l.copyTo(to, copy.getId()));
            }
            claimService.useTags(to, copy.getTags());
        }
        logs.flush();
        lines.flush();

        // numbered claims take the other sheet's next numbers, in the order they were opened
        Map<String, String> renumbered = new HashMap<>();
        List<Claim> numbered = moving.stream().filter(c -> c.getNumber() != null)
                .sorted(Comparator.comparing((Claim c) -> openedOn(c, logOf.get(c.getId())))
                        .thenComparing(Claim::getId))
                .toList();
        for (Claim c : numbered) {
            Claim copy = copyOf.get(c.getId());
            String number = claimService.nextNumber(to, copy.getPeriodDate());
            copy.setNumber(number);
            renumbered.put(c.getNumber(), number);
        }
        // a correction or a split names the claim it came from by its number there
        for (Claim copy : copyOf.values()) {
            if (copy.getCorrects() != null && renumbered.containsKey(copy.getCorrects())) {
                copy.setCorrects(renumbered.get(copy.getCorrects()));
            }
            if (copy.getSplitFrom() != null && renumbered.containsKey(copy.getSplitFrom())) {
                copy.setSplitFrom(renumbered.get(copy.getSplitFrom()));
            }
        }
        claims.saveAllAndFlush(copyOf.values());

        // their statements go with them: counted with the receiver's own, whose last stays theirs
        statements.carry(sheetId, from.getId(), to, arrived.getId());

        // the person leaves this sheet entirely
        List<Long> movedIds = moving.stream().map(Claim::getId).toList();
        comments.deleteAll(comments.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(cm -> movedIds.contains(cm.getClaimId())).toList());
        lines.deleteAll(lines.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(l -> movedIds.contains(l.getClaimId())).toList());
        logs.deleteAll(logOf.values().stream().flatMap(List::stream).toList());
        claims.deleteAll(moving);
        patrons.deleteAll(patrons.findByPersonIdOrderByIdAsc(from.getId()));
        patrons.deleteAll(patrons.findByPatronIdOrderByIdAsc(from.getId()));
        poolMembers.deleteAll(poolMembers.findByPersonIdOrderByIdAsc(from.getId()));
        // their crew memberships are dropped; the crews they lead keep their members and have no lead
        crewMembers.deleteAll(crewMembers.findByPersonIdOrderByIdAsc(from.getId()));
        for (Crew c : crews.findByLeadId(from.getId())) {
            c.setLeadId(null);
        }
        crewMembers.flush();
        crews.flush();
        for (Period p : periods.findBySheetIdOrderByFromDateAsc(sheetId)) {
            p.getPersonTotals().remove(from.getId());
            p.getPersonCarried().remove(from.getId());
            p.getPersonOpenings().remove(from.getId());
        }
        statements.deleteBySheetIdAndPersonId(sheetId, from.getId());
        watches.deleteByPersonId(from.getId());
        snapshots.deleteByPersonId(from.getId());
        people.delete(from);
        people.flush();

        // merged: their name and aliases join the other's aliases
        if (into != null) {
            names.forEach(into::addAlias);
            people.saveAndFlush(into);
        }

        audit.change("PERSON_TRANSFERRED", sheetId, by, "name", from.getName(), "to", to);
        rollup.report(sheetId, by, beforeHere);
        audit.change("PERSON_TRANSFERRED", to, by, "name", from.getName(), "from", sheetId);
        if (into != null) {
            audit.change("PERSON_MERGED", to, by, "from", from.getName(), "into", into.getName());
        }
        rollup.report(to, by, beforeThere);
    }

    /**
     * Undo the transfer that brought a person to this sheet: on the same sheet-today they arrived, a
     * steward transfers them back to the sheet they came from, by exactly the transfer's rules and
     * lines, and this sheet then records PERSON_TRANSFER_UNDONE. Refused (409) for anyone else, on any
     * later day, and for a person who did not arrive by a transfer.
     */
    @Transactional
    public void undo(String sheetId, Long id, String by) {
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward undoes a transfer");
        }
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String origin = person.getOriginSheet();
        LocalDate arrived = person.getArrivedOn();
        if (origin == null || arrived == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person did not arrive by a transfer");
        }
        if (!arrived.equals(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a transfer is undone only on the day it arrived");
        }
        String name = person.getName();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        transfer(sheetId, id, origin, by);
        audit.change("PERSON_TRANSFER_UNDONE", sheetId, by, "name", name, "to", origin);
        rollup.report(sheetId, by, before);
    }

    /** The sheet's today when a claim was opened: its first OPEN log line, else its date. */
    private static LocalDate openedOn(Claim c, List<ClaimLogEntry> log) {
        return log.stream().filter(e -> e.getStatus() == ClaimStatus.OPEN).map(ClaimLogEntry::getOn).findFirst()
                .orElse(c.getDate());
    }
}
