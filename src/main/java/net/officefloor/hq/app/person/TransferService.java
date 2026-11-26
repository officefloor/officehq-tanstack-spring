package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimCommentRepository;
import net.officefloor.hq.app.claim.ClaimLine;
import net.officefloor.hq.app.claim.ClaimLineRepository;
import net.officefloor.hq.app.claim.ClaimShareRepository;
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
import net.officefloor.hq.app.statement.StatementService;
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
    private final ClaimLineRepository lines;
    private final SheetTagRepository sheetTags;
    private final ClaimService claimService;
    private final PatronRepository patrons;
    private final PoolRepository pools;
    private final StatementService statementService;
    private final WatchRepository watches;
    private final RoleService roles;
    private final SheetService sheets;
    private final RollupService rollup;
    private final Audit audit;
    private final PersonSnapshotRepository snapshots;
    private final ClaimShareRepository shares;

    public TransferService(PersonRepository people, ClaimRepository claims, ClaimLogRepository logs,
                           ClaimCommentRepository comments, ClaimLineRepository lines, SheetTagRepository sheetTags,
                           ClaimService claimService, PatronRepository patrons, PoolRepository pools,
                           StatementService statementService,
                           WatchRepository watches, RoleService roles, SheetService sheets, RollupService rollup, Audit audit, PersonSnapshotRepository snapshots,
                           ClaimShareRepository shares) {
        this.shares = shares;
        this.snapshots = snapshots;
        this.people = people;
        this.claims = claims;
        this.logs = logs;
        this.comments = comments;
        this.lines = lines;
        this.sheetTags = sheetTags;
        this.claimService = claimService;
        this.patrons = patrons;
        this.pools = pools;
        this.statementService = statementService;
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
     * statement bound are kept and their statements go with them; references and holds are not
     * carried. Here the person
     * leaves entirely: patron links, pool memberships and watches are dropped.
     * Refused (403) to anyone but a steward, and (409) for a retired person, a transfer to this sheet,
     * or when their contact is already on the other sheet. When their name or an alias is already
     * on the other sheet (as names are compared), they are merged into that person there exactly as a
     * merge does (claims listed after theirs, figures a statement bound kept, name and aliases joined,
     * statements counted among theirs with their last statement staying theirs, or, having none,
     * becoming the transferred one's),
     * refused (409) when that person is retired or more than one person there matches.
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

        // A person on the other sheet going by their name or an alias (as names are compared) takes
        // them in, exactly as a merge does; otherwise no contact of theirs may already be there.
        List<String> names = new ArrayList<>();
        names.add(from.getName());
        names.addAll(from.getAliases());
        Person into = null;
        for (String name : names) {
            List<Person> found = new ArrayList<>(people.findBySheetIdAndNameIgnoreCase(to, name.strip()));
            found.addAll(people.findBySheetIdAndAlias(to, name.strip()));
            for (Person p : found) {
                if (into != null && !into.getId().equals(p.getId())) {
                    throw new BadTransferException(from.getName() + " matches more than one person on sheet " + to);
                }
                into = p;
            }
        }
        if (into != null && into.isRetired()) {
            throw new BadTransferException(from.getName() + " cannot be merged into retired " + into.getName());
        }
        if (into == null && from.getContact() != null
                && !people.findBySheetIdAndContact(to, from.getContact()).isEmpty()) {
            throw new DuplicateContactException(to, from.getContact());
        }

        // The person, on the other sheet: merged into the one already there (their name and aliases
        // becoming that person's aliases; grades, terms and contact dropped), or arriving afresh.
        Person arrived;
        if (into != null) {
            arrived = into;
            arrived.addAlias(from.getName());
            from.getAliases().forEach(arrived::addAlias);
            people.saveAndFlush(arrived);
        } else {
            arrived = new Person(to, from.getName(), from.getFirstGrade());
            from.getGradesFrom().forEach(arrived::setGradeFrom);
            from.getTermsFrom().forEach(arrived::setTermsFrom);
            arrived.setTerms(from.getTerms());
            arrived.setContact(from.getContact());
            arrived.setTags(from.getTags());
            from.getAliases().forEach(arrived::addAlias);
            arrived.setPosition(people.nextPosition(to));
            arrived.setOriginSheetId(sheetId);
            arrived.setArrivedOn(sheets.today(to));
            arrived = people.saveAndFlush(arrived);
            for (String tag : arrived.getTags()) {
                if (!sheetTags.existsBySheetIdAndTag(to, tag)) {
                    sheetTags.saveAndFlush(new SheetTag(to, tag));
                }
            }
        }

        // Their claims, in the order they were added, listed in that order (the newest still first).
        List<Claim> theirs = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, from.getId());
        List<Claim> copies = new ArrayList<>();
        List<LocalDate> openedOn = new ArrayList<>();
        for (Claim c : theirs) {
            Claim fresh = c.copyFor(to, arrived.getId(), claims.nextListed());
            Claim copy = claims.saveAndFlush(fresh);
            copies.add(copy);
            List<ClaimLogEntry> log = logs.findByClaimIdOrderByIdAsc(c.getId());
            openedOn.add(log.stream().filter(e -> e.getStatus() == ClaimStatus.OPEN)
                    .map(ClaimLogEntry::getOn).filter(d -> d != null).findFirst().orElse(LocalDate.MAX));
            for (ClaimLogEntry e : log) {
                logs.save(new ClaimLogEntry(to, copy.getId(), e.getStatus(), e.getBy(), e.getOn(), e.getDue()));
            }
            // Its lines go along with it.
            for (ClaimLine l : lines.findByClaimIdOrderByIdAsc(c.getId())) {
                lines.save(new ClaimLine(to, copy.getId(), l.getLabel(), l.getQty(), l.getUnit()));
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

        // Their statements go along, counting among those of the person they arrive as.
        statementService.handOver(sheetId, from.getId(), to, arrived.getId());

        // Here they leave entirely.
        patrons.deleteAll(patrons.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(p -> p.getPersonId().equals(from.getId()) || p.getPatronId().equals(from.getId()))
                .toList());
        for (Pool pool : pools.findBySheetIdOrderByIdAsc(sheetId)) {
            pool.getMembers().removeIf(m -> from.getId().equals(m.getPersonId()));
        }
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(from.getId()));
        // Shares do not go along: those of their claims, and those they hold, are dropped.
        shares.deleteAll(shares.findByPersonIdOrderByIdAsc(from.getId()));
        for (Claim c : theirs) {
            shares.deleteAll(shares.findByClaimIdOrderByIdAsc(c.getId()));
        }
        shares.flush();
        for (Claim c : theirs) {
            comments.deleteAll(comments.findByClaimIdOrderByIdAsc(c.getId()));
            lines.deleteAll(lines.findByClaimIdOrderByIdAsc(c.getId()));
            logs.deleteAll(logs.findByClaimIdOrderByIdAsc(c.getId()));
        }
        logs.flush();
        claims.deleteAll(theirs);
        claims.flush();
        people.flush();
        snapshots.deleteAll(snapshots.findByPersonIdOrderByIdAsc(from.getId()));
        people.delete(from);
        people.flush();

        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + sheetId + " by=" + by
                + " name=" + from.getName() + " to=" + to);
        rollup.recordChanges(sheetId, user, beforeHere);
        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + to + " by=" + by
                + " name=" + from.getName() + " from=" + sheetId);
        if (into != null) {
            audit.recordOnCommit("PERSON_MERGED sheet=" + to + " by=" + by
                    + " from=" + from.getName() + " into=" + into.getName());
        }
        rollup.recordChanges(to, user, beforeThere);
        return arrived;
    }

    /**
     * Undoes the transfer that brought person {@code id} to sheet {@code sheetId}: on the same sheet's
     * today they arrived, a steward transfers them back to the sheet they came from, exactly as a
     * transfer does, and this sheet then records the undoing. Refused (403) to anyone but a steward,
     * and (409) for a person who did not arrive by transfer or on any later day.
     */
    @Transactional
    public Person undo(String sheetId, String user, Long id) {
        String by = user.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new PermissionDeniedException(by + " is not a steward: only a steward may undo a transfer");
        }
        RollupService.Snapshot beforeHere = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        String origin = person.getOriginSheetId();
        LocalDate arrivedOn = person.getArrivedOn();
        if (origin == null || arrivedOn == null) {
            throw new BadTransferException(person.getName() + " did not arrive by transfer");
        }
        if (!arrivedOn.equals(sheets.today(sheetId))) {
            throw new BadTransferException(person.getName() + " did not arrive on this sheet's today");
        }
        String name = person.getName();
        Person back = transfer(sheetId, by, id, origin);
        audit.recordOnCommit("PERSON_TRANSFER_UNDONE sheet=" + sheetId + " by=" + by
                + " name=" + name + " to=" + origin);
        rollup.recordChanges(sheetId, by, beforeHere);
        return back;
    }
}
