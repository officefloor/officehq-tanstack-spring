package net.officefloor.hq.app.person;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.patron.Patron;
import net.officefloor.hq.app.patron.PatronRepository;
import net.officefloor.hq.app.pool.PoolMember;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statement.Statement;
import net.officefloor.hq.app.statement.StatementRepository;
import net.officefloor.hq.app.watch.WatchRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A steward merges a person into another on the same sheet. The merged person's claims move to the
 * other (numbers and dates kept, listed after the other's claims in the order they were added, each
 * keeping any figure a statement bound); their name and aliases become the other's aliases; their
 * patrons are added to the other's (never the other themselves, never twice) and anyone naming them
 * as patron names the other instead (never twice, never themselves); their pool memberships move to
 * the other (shares added where the other is already a member). Their statements move to the other
 * (the other's count becomes both together; the other's last statement stays theirs, or, having
 * none, becomes the merged person's). Their holds, watchers and contact are dropped, and the merged person is removed. Audited as PERSON_MERGED, then the
 * figures that moved. Anyone but a steward, a merge into the same person, or either person retired
 * is refused.
 */
@Service
public class PersonMergeService {

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final StatementRepository statements;
    private final PatronRepository patrons;
    private final PoolMemberRepository poolMembers;
    private final net.officefloor.hq.app.crew.CrewService crews;
    private final WatchRepository watches;
    private final RoleService roles;
    private final SheetService sheets;
    private final RollupService rollup;
    private final Audit audit;
    private final net.officefloor.hq.app.period.PeriodRepository periods;

    public PersonMergeService(PersonRepository people, ClaimRepository claims, StatementRepository statements,
            PatronRepository patrons, PoolMemberRepository poolMembers, WatchRepository watches, RoleService roles,
            SheetService sheets, RollupService rollup, Audit audit,
            net.officefloor.hq.app.crew.CrewService crews, net.officefloor.hq.app.period.PeriodRepository periods) {
        this.crews = crews;
        this.periods = periods;
        this.people = people;
        this.claims = claims;
        this.statements = statements;
        this.patrons = patrons;
        this.poolMembers = poolMembers;
        this.watches = watches;
        this.roles = roles;
        this.sheets = sheets;
        this.rollup = rollup;
        this.audit = audit;
    }

    @Transactional
    public Person merge(String sheetId, String user, long fromId, long intoId) {
        sheets.lock(sheetId, user);
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can merge people");
        }
        Person from = person(sheetId, fromId);
        Person into = person(sheetId, intoId);
        if (from.getId().equals(into.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A person cannot be merged into themselves");
        }
        if (from.isRetired() || into.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A retired person cannot be merged");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);

        // Claims: moved in the order they were added, each listed as the other's newest.
        List<Claim> moving = claims.findBySheetIdAndPersonId(sheetId, from.getId()).stream()
                .sorted(Comparator.comparing(Claim::getId)).toList();
        for (Claim claim : moving) {
            // A figure a statement bound the claim to goes with it.
            claim.moveTo(into.getId(), claims.nextListSeq());
        }
        claims.saveAllAndFlush(moving);

        // Name and aliases become the other's aliases.
        into.addAlias(from.getName());
        from.getAliases().forEach(into::addAlias);

        // Patrons.
        for (Patron link : patrons.findBySheetIdOrderByIdAsc(sheetId)) {
            boolean fromNames = link.getPersonId().equals(from.getId());
            boolean fromNamed = link.getPatronId().equals(from.getId());
            if (!fromNames && !fromNamed) {
                continue;
            }
            long owner = fromNames ? into.getId() : link.getPersonId();
            long patron = fromNamed ? into.getId() : link.getPatronId();
            if (owner == patron || patrons.existsByPersonIdAndPatronId(owner, patron)) {
                patrons.delete(link);
            } else {
                link.setPersonId(owner);
                link.setPatronId(patron);
                patrons.save(link);
            }
            patrons.flush();
        }

        // Pool memberships.
        for (PoolMember member : poolMembers.findByPersonIdOrderByIdAsc(from.getId())) {
            Optional<PoolMember> existing = poolMembers.findByPoolIdAndPersonId(member.getPoolId(), into.getId());
            if (existing.isPresent()) {
                existing.get().setShare(existing.get().getShare().add(member.getShare()));
                poolMembers.save(existing.get());
                poolMembers.delete(member);
            } else {
                member.setPersonId(into.getId());
                poolMembers.save(member);
            }
            poolMembers.flush();
        }

        // The figures each period fixed for them (at closing), and their opening balances, are added to the other's.
        for (net.officefloor.hq.app.period.Period period : periods.findBySheetIdOrderByFromDateAsc(sheetId)) {
            fold(period.getPersonTotals(), from.getId(), into.getId());
            fold(period.getPersonCarried(), from.getId(), into.getId());
            fold(period.getPersonOpenings(), from.getId(), into.getId());
            periods.save(period);
        }
        periods.flush();

        // Statements move to the other, counted with theirs; their last statement stays their own
        // (absorbed ones are never last) unless they have none. Watchers are dropped.
        List<Statement> fromStatements = statements.findBySheetIdAndPersonId(sheetId, from.getId()).stream()
                .sorted(Comparator.comparing(Statement::getId)).toList();
        boolean intoHasOwn = !statements.findBySheetIdAndPersonId(sheetId, into.getId()).isEmpty();
        List<Statement> movedStatements = fromStatements.stream()
                .map(s -> s.movedTo(sheetId, into.getId(), intoHasOwn)).toList();
        statements.deleteAll(fromStatements);
        statements.flush();
        statements.saveAllAndFlush(movedStatements);
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(from.getId()));
        watches.flush();
        String fromName = from.getName();
        crews.merged(from.getId(), into.getId());
        people.delete(from);
        people.flush();
        Person saved = people.saveAndFlush(into);

        audit.recordOnCommit("PERSON_MERGED sheet=" + sheetId + " by=" + user
                + " from=" + fromName + " into=" + saved.getName());
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    private static void fold(java.util.Map<Long, java.math.BigDecimal> figures, Long fromId, Long intoId) {
        java.math.BigDecimal moved = figures.remove(fromId);
        if (moved != null) {
            figures.merge(intoId, moved, java.math.BigDecimal::add);
        }
    }

    private Person person(String sheetId, long id) {
        return people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
    }
}
