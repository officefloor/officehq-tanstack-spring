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
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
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
    private final ClaimRepository claims;
    private final ClaimLogRepository logs;
    private final ClaimCommentRepository comments;
    private final ClaimService claimService;
    private final StatementRepository statements;
    private final PoolMemberRepository poolMembers;
    private final PeriodRepository periods;
    private final SheetService sheets;
    private final RoleService roles;
    private final RollupService rollup;
    private final Audit audit;

    public PersonTransferService(PersonRepository people, PersonPatronRepository patrons,
            PersonWatchRepository watches, ClaimRepository claims, ClaimLogRepository logs,
            ClaimCommentRepository comments, ClaimService claimService, StatementRepository statements,
            PoolMemberRepository poolMembers, PeriodRepository periods, SheetService sheets, RoleService roles,
            RollupService rollup, Audit audit) {
        this.people = people;
        this.patrons = patrons;
        this.watches = watches;
        this.claims = claims;
        this.logs = logs;
        this.comments = comments;
        this.claimService = claimService;
        this.statements = statements;
        this.poolMembers = poolMembers;
        this.periods = periods;
        this.sheets = sheets;
        this.roles = roles;
        this.rollup = rollup;
        this.audit = audit;
    }

    /**
     * Transfer a person to another sheet. They arrive with every grade they were given (and its
     * from-date), their terms, contact and aliases, and their claims with their status, dates, notes,
     * frozen figures, tags and logs; each claim that had a number takes the next number of the other
     * sheet, in the order the claims were opened (by the sheet's today when each was opened, then by
     * the order they were added). Figures a statement bound are lost (their statement count starts at
     * 0) and references are not carried. They leave this sheet entirely: their patron links, pool
     * memberships, watches, statements and holds are dropped. Refused (409) for a user who is not a
     * steward, a retired person, this sheet's own id (or none), an archived other sheet, and a name,
     * alias or contact already on the other sheet.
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
        for (String name : names) {
            if (people.existsBySheetIdAndNameIgnoreCase(to, name) || people.aliasInUse(to, name, null)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, name + " is already on the other sheet");
            }
        }
        // nor any name or alias used on another sheet of the other sheet's tree (the person themselves,
        // who leave this sheet, aside)
        java.util.List<String> tree = new ArrayList<>(sheets.tree(to));
        java.util.Set<String> used = people.namesAndAliasesOn(tree, from.getId());
        for (String name : names) {
            if (used.contains(PersonService.key(name))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, name + " is already used in the other sheet's tree");
            }
        }
        if (from.getContact() != null && people.existsBySheetIdAndContact(to, from.getContact())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the contact is already on the other sheet");
        }

        sheets.load(to);
        RollupService.Snapshot beforeHere = rollup.snapshot(sheetId);
        RollupService.Snapshot beforeThere = rollup.snapshot(to);

        // the person arrives on the other sheet
        Person newcomer = from.copyTo(to);
        newcomer.setPosition(people.nextPosition(to));
        Person arrived = people.saveAndFlush(newcomer);

        // their claims, in the order they were added, each with its log
        List<Claim> moving = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, from.getId()).stream()
                .sorted(Comparator.comparing(Claim::getId)).toList();
        Map<Long, List<ClaimLogEntry>> logOf = new HashMap<>();
        for (Claim c : moving) {
            logOf.put(c.getId(), logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
        }
        Map<Long, Claim> copyOf = new HashMap<>();
        for (Claim c : moving) {
            Claim copy = claims.saveAndFlush(c.copyTo(to, arrived.getId()));
            copyOf.put(c.getId(), copy);
            for (ClaimLogEntry e : logOf.get(c.getId())) {
                logs.save(e.copyTo(to, copy.getId()));
            }
            claimService.useTags(to, copy.getTags());
        }
        logs.flush();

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

        // the person leaves this sheet entirely
        List<Long> movedIds = moving.stream().map(Claim::getId).toList();
        comments.deleteAll(comments.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(cm -> movedIds.contains(cm.getClaimId())).toList());
        logs.deleteAll(logOf.values().stream().flatMap(List::stream).toList());
        claims.deleteAll(moving);
        patrons.deleteAll(patrons.findByPersonIdOrderByIdAsc(from.getId()));
        patrons.deleteAll(patrons.findByPatronIdOrderByIdAsc(from.getId()));
        poolMembers.deleteAll(poolMembers.findByPersonIdOrderByIdAsc(from.getId()));
        for (Period p : periods.findBySheetIdOrderByFromDateAsc(sheetId)) {
            p.getPersonTotals().remove(from.getId());
        }
        statements.deleteBySheetIdAndPersonId(sheetId, from.getId());
        watches.deleteByPersonId(from.getId());
        people.delete(from);
        people.flush();

        audit.change("PERSON_TRANSFERRED", sheetId, by, "name", from.getName(), "to", to);
        rollup.report(sheetId, by, beforeHere);
        audit.change("PERSON_TRANSFERRED", to, by, "name", from.getName(), "from", sheetId);
        rollup.report(to, by, beforeThere);
    }

    /** The sheet's today when a claim was opened: its first OPEN log line, else its date. */
    private static LocalDate openedOn(Claim c, List<ClaimLogEntry> log) {
        return log.stream().filter(e -> e.getStatus() == ClaimStatus.OPEN).map(ClaimLogEntry::getOn).findFirst()
                .orElse(c.getDate());
    }
}
