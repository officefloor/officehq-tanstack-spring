package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimCommentRepository;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.claim.SheetTagRepository;
import net.officefloor.hq.app.patron.PatronRepository;
import net.officefloor.hq.app.pool.Pool;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statement.StatementRepository;
import net.officefloor.hq.app.watch.WatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward transfers a person to another sheet: the person arrives there with their grades, terms,
 * contact and aliases, and their claims (status, dates, notes, frozen figures, tags and logs), and
 * leaves this sheet entirely.
 */
@Service
public class TransferService {

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final ClaimLogRepository logs;
    private final ClaimCommentRepository comments;
    private final SheetTagRepository sheetTags;
    private final ClaimService claimService;
    private final PatronRepository patrons;
    private final PoolRepository pools;
    private final StatementRepository statements;
    private final WatchRepository watches;
    private final RoleService roles;
    private final SheetService sheets;
    private final RollupService rollup;
    private final Audit audit;

    public TransferService(PersonRepository people, ClaimRepository claims, ClaimLogRepository logs,
                           ClaimCommentRepository comments, SheetTagRepository sheetTags,
                           ClaimService claimService, PatronRepository patrons, PoolRepository pools,
                           StatementRepository statements, WatchRepository watches, RoleService roles,
                           SheetService sheets, RollupService rollup, Audit audit) {
        this.people = people;
        this.claims = claims;
        this.logs = logs;
        this.comments = comments;
        this.sheetTags = sheetTags;
        this.claimService = claimService;
        this.patrons = patrons;
        this.pools = pools;
        this.statements = statements;
        this.watches = watches;
        this.roles = roles;
        this.sheets = sheets;
        this.rollup = rollup;
        this.audit = audit;
    }

    /**
     * Transfers person {@code id} to sheet {@code toSheetId} (started empty when never used). On the
     * other sheet the person has every grade they were given (and its from-date), their terms, contact
     * and aliases; their claims keep their status, dates, notes, frozen figures, tags and logs, are
     * listed in the same order, and each one that had a number takes the other sheet's next, in the
     * order they were opened (by the sheet's today then, then the order they were added). Figures a
     * statement bound are lost, and references, statements and holds are not carried. Here the person
     * leaves entirely: patron links, pool memberships, statements and watches are dropped.
     * Refused (403) to anyone but a steward, and (409) for a retired person, a transfer to this sheet,
     * or when the person's name, an alias or their contact is already on the other sheet.
     */
    @Transactional
    public Person transfer(String sheetId, String user, Long id, String toSheetId) {
        String by = user.strip();
        String to = toSheetId == null ? "" : toSheetId.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new PermissionDeniedException(by + " is not a steward: only a steward may transfer people");
        }
        Person from = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        if (from.isRetired()) {
            throw new BadTransferException("A retired person cannot be transferred");
        }
        if (to.isEmpty() || to.equals(sheetId)) {
            throw new BadTransferException(from.getName() + " is already on sheet " + sheetId);
        }
        sheets.load(to, by);
        sheets.requireNotArchived(to);

        // Both sheets locked, always in the same order, before either's figures are taken.
        RollupService.Snapshot beforeHere;
        RollupService.Snapshot beforeThere;
        if (sheetId.compareTo(to) < 0) {
            beforeHere = rollup.snapshot(sheetId);
            beforeThere = rollup.snapshot(to);
        } else {
            beforeThere = rollup.snapshot(to);
            beforeHere = rollup.snapshot(sheetId);
        }

        // No name, alias or contact of theirs may already be on the other sheet.
        List<String> names = new ArrayList<>();
        names.add(from.getName());
        names.addAll(from.getAliases());
        for (String name : names) {
            if (!people.findBySheetIdAndNameIgnoreCase(to, name).isEmpty()
                    || !people.findBySheetIdAndAlias(to, name).isEmpty()) {
                throw new DuplicatePersonNameException(to, name);
            }
        }
        if (from.getContact() != null && !people.findBySheetIdAndContact(to, from.getContact()).isEmpty()) {
            throw new DuplicateContactException(to, from.getContact());
        }

        // The person, on the other sheet.
        Person arrived = new Person(to, from.getName(), from.getFirstGrade());
        from.getGradesFrom().forEach(arrived::setGradeFrom);
        arrived.setTerms(from.getTerms());
        arrived.setContact(from.getContact());
        from.getAliases().forEach(arrived::addAlias);
        arrived.setPosition(people.nextPosition(to));
        arrived.setOriginSheetId(sheetId);
        arrived = people.saveAndFlush(arrived);

        // Their claims, in the order they were added, listed in that order (the newest still first).
        List<Claim> theirs = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, from.getId());
        List<Claim> copies = new ArrayList<>();
        List<LocalDate> openedOn = new ArrayList<>();
        for (Claim c : theirs) {
            Claim copy = claims.saveAndFlush(c.copyFor(to, arrived.getId(), claims.nextListed()));
            copies.add(copy);
            List<ClaimLogEntry> log = logs.findByClaimIdOrderByIdAsc(c.getId());
            openedOn.add(log.stream().filter(e -> e.getStatus() == ClaimStatus.OPEN)
                    .map(ClaimLogEntry::getOn).filter(d -> d != null).findFirst().orElse(LocalDate.MAX));
            for (ClaimLogEntry e : log) {
                logs.save(new ClaimLogEntry(to, copy.getId(), e.getStatus(), e.getBy(), e.getOn(), e.getDue()));
            }
            for (String tag : c.getTags()) {
                if (!sheetTags.existsBySheetIdAndTag(to, tag)) {
                    sheetTags.saveAndFlush(new SheetTag(to, tag));
                }
            }
        }
        // Numbers: each claim that had one takes the other sheet's next, in the order they were opened.
        List<Integer> numbered = new ArrayList<>();
        for (int i = 0; i < theirs.size(); i++) {
            if (theirs.get(i).getNumber() != null) numbered.add(i);
        }
        numbered.sort(Comparator.comparing((Integer i) -> openedOn.get(i)).thenComparing(i -> i));
        for (int i : numbered) {
            Claim copy = copies.get(i);
            copy.setNumber(claimService.nextNumber(to, copy));
            claims.flush();
        }
        logs.flush();

        // Here they leave entirely.
        patrons.deleteAll(patrons.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(p -> p.getPersonId().equals(from.getId()) || p.getPatronId().equals(from.getId()))
                .toList());
        for (Pool pool : pools.findBySheetIdOrderByIdAsc(sheetId)) {
            pool.getMembers().removeIf(m -> from.getId().equals(m.getPersonId()));
        }
        statements.deleteAll(statements.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(s -> s.getPersonId().equals(from.getId())).toList());
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(from.getId()));
        for (Claim c : theirs) {
            comments.deleteAll(comments.findByClaimIdOrderByIdAsc(c.getId()));
            logs.deleteAll(logs.findByClaimIdOrderByIdAsc(c.getId()));
        }
        logs.flush();
        claims.deleteAll(theirs);
        claims.flush();
        people.flush();
        people.delete(from);
        people.flush();

        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + sheetId + " by=" + by
                + " name=" + from.getName() + " to=" + to);
        rollup.recordChanges(sheetId, user, beforeHere);
        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + to + " by=" + by
                + " name=" + arrived.getName() + " from=" + sheetId);
        rollup.recordChanges(to, user, beforeThere);
        return arrived;
    }
}
