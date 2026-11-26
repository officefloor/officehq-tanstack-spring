package net.officefloor.hq.app.person;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimShare;
import net.officefloor.hq.app.claim.ClaimShareRepository;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.patron.Patron;
import net.officefloor.hq.app.patron.PatronRepository;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.pool.Pool;
import net.officefloor.hq.app.pool.PoolMember;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.statement.StatementService;
import net.officefloor.hq.app.watch.WatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward merges one person into another: the merged person's claims, names, patrons and pool
 * memberships go to the other, and the merged person leaves the sheet.
 */
@Service
public class MergeService {

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final PatronRepository patrons;
    private final PoolRepository pools;
    private final CrewRepository crews;
    private final StatementService statements;
    private final WatchRepository watches;
    private final RoleService roles;
    private final RollupService rollup;
    private final Audit audit;
    private final PersonSnapshotRepository snapshots;
    private final ClaimShareRepository shares;
    private final PeriodRepository periods;

    public MergeService(PersonRepository people, ClaimRepository claims, PatronRepository patrons,
                        PoolRepository pools, StatementService statements, WatchRepository watches,
                        RoleService roles, RollupService rollup, Audit audit, PersonSnapshotRepository snapshots,
                        CrewRepository crews, ClaimShareRepository shares, PeriodRepository periods) {
        this.periods = periods;
        this.shares = shares;
        this.snapshots = snapshots;
        this.people = people;
        this.claims = claims;
        this.patrons = patrons;
        this.pools = pools;
        this.crews = crews;
        this.statements = statements;
        this.watches = watches;
        this.roles = roles;
        this.rollup = rollup;
        this.audit = audit;
    }

    /**
     * Merges person {@code id} into person {@code intoId}. The merged person's claims move to the
     * other (numbers and dates kept, listed after the other's claims in the order they were added,
     * each keeping any figure a statement bound); their name and aliases become the other's aliases;
     * their patrons are added to the other's (not the other themselves, no repeats), and anyone naming
     * them as patron names the other instead (no repeats); their pool memberships move to the other
     * (shares added when the other is already a member), as do their crew lead and memberships; their figures in each period (fixed due-totals, carried, opening balances) are added to the other's; their statements count among the other's (the
     * other's last statement stays theirs, or, having none, becomes the merged one's). Their holds,
     * watchers and contact are dropped, and they leave the sheet. Refused (403) to anyone but a steward, and (409)
     * for a merge of a person into themselves or when either of them is retired.
     */
    @Transactional
    public Person merge(String sheetId, String user, Long id, Long intoId) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String by = user.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new PermissionDeniedException(by + " is not a steward: only a steward may merge people");
        }
        Person from = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        Person into = people.findByIdAndSheetId(intoId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, intoId));
        if (from.getId().equals(into.getId())) {
            throw new BadMergeException(from.getName() + " cannot be merged into themselves");
        }
        if (from.isRetired() || into.isRetired()) {
            throw new BadMergeException("A retired person cannot be merged, nor merged into");
        }

        // Claims: in the order they were added, each listed as the other's newest.
        for (Claim c : claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, from.getId())) {
            c.moveTo(into.getId(), claims.nextListed());
        }

        claims.flush();

        // Shares: the merged person's go to the other; one the other would hold of their own claim, or
        // hold twice, is dropped.
        Set<List<Long>> holding = new HashSet<>();
        List<ClaimShare> droppedShares = new ArrayList<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            if (from.getId().equals(s.getPersonId())) {
                s.moveTo(into.getId());
            }
            Long owner = claims.findById(s.getClaimId()).map(Claim::getPersonId).orElse(null);
            if (s.getPersonId().equals(owner) || !holding.add(List.of(s.getClaimId(), s.getPersonId()))) {
                droppedShares.add(s);
            }
        }
        shares.deleteAll(droppedShares);
        shares.flush();

        // Names: the merged name and aliases become the other's aliases.
        into.addAlias(from.getName());
        from.getAliases().forEach(into::addAlias);

        // Patrons: the merged person's go to the other; naming the merged person names the other.
        List<Patron> all = patrons.findBySheetIdOrderByIdAsc(sheetId);
        Set<List<Long>> kept = new HashSet<>();
        List<Patron> involved = new ArrayList<>();
        for (Patron p : all) {
            if (p.getPersonId().equals(from.getId()) || p.getPatronId().equals(from.getId())) {
                involved.add(p);
            } else {
                kept.add(List.of(p.getPersonId(), p.getPatronId()));
            }
        }
        // Moved in place, so each keeps its place in the order the patrons were named (shares follow it).
        List<Patron> dropped = new ArrayList<>();
        for (Patron p : involved) {
            Long person = p.getPersonId().equals(from.getId()) ? into.getId() : p.getPersonId();
            Long patron = p.getPatronId().equals(from.getId()) ? into.getId() : p.getPatronId();
            if (!person.equals(patron) && kept.add(List.of(person, patron))) {
                p.moveTo(person, patron);
            } else {
                dropped.add(p);
            }
        }
        patrons.deleteAll(dropped);
        patrons.flush();

        // Pools: the memberships move to the other, shares added where they are already a member.
        for (Pool pool : pools.findBySheetIdOrderByIdAsc(sheetId)) {
            PoolMember merged = null;
            PoolMember other = null;
            for (PoolMember m : pool.getMembers()) {
                if (from.getId().equals(m.getPersonId())) merged = m;
                if (into.getId().equals(m.getPersonId())) other = m;
            }
            if (merged == null) continue;
            if (other != null) {
                other.addShare(merged.getShare());
                pool.getMembers().remove(merged);
            } else {
                merged.moveTo(into.getId());
            }
        }

        // Crews: the merged person's lead or membership goes to the other.
        for (Crew crew : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            crew.mergePerson(from.getId(), into.getId());
        }
        crews.flush();

        // Periods: the merged person's fixed figures (and opening balances) are added to the other's.
        for (Period period : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            period.mergePerson(from.getId(), into.getId());
        }
        periods.flush();

        // Statements go to the other; watchers are dropped; holds, grades and contact go with the person.
        statements.handOver(sheetId, from.getId(), sheetId, into.getId());
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(from.getId()));
        people.flush();
        snapshots.deleteAll(snapshots.findByPersonIdOrderByIdAsc(from.getId()));
        people.delete(from);
        people.flush();

        audit.recordOnCommit("PERSON_MERGED sheet=" + sheetId + " by=" + by
                + " from=" + from.getName() + " into=" + into.getName());
        rollup.recordChanges(sheetId, user, before);
        return into;
    }
}
