package net.officefloor.hq.app.person;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.pool.PoolMember;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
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
 * Merging a person into another on the same sheet (a steward only). The merged person's claims move to
 * the other (numbers and dates kept, listed after the other's claims in the order they were added, each
 * keeping any figure a statement bound it to); their statements are carried to the other (who counts
 * them with their own, their last statement staying their own, or, having none, becoming the merged
 * person's last); their name and aliases become aliases of the other; their
 * patrons are added to the other's (never the other themselves, no repeats); anyone naming them as patron
 * names the other instead (no repeats); their pool memberships move to the other (shares added where the
 * other is already a member); a closed period's fixed due-total for them is added to the other's. Their
 * holds, watchers and contact are dropped, and they leave the sheet.
 */
@Service
public class PersonMergeService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final RoleService roles;
    private final RollupService rollup;
    private final Audit audit;
    private final ClaimRepository claims;
    private final PersonAliasRepository aliases;
    private final PatronRepository patrons;
    private final PersonWatchRepository watches;
    private final StatementRepository statements;
    private final StatementBindingRepository bindings;
    private final PoolMemberRepository poolMembers;
    private final PeriodRepository periods;
    private final net.officefloor.hq.app.crew.CrewService crews;

    public PersonMergeService(PersonRepository people, SheetService sheets, RoleService roles, RollupService rollup,
            Audit audit, ClaimRepository claims, PersonAliasRepository aliases, PatronRepository patrons,
            PersonWatchRepository watches, StatementRepository statements, StatementBindingRepository bindings,
            PoolMemberRepository poolMembers, PeriodRepository periods,
            net.officefloor.hq.app.crew.CrewService crews) {
        this.crews = crews;
        this.people = people;
        this.sheets = sheets;
        this.roles = roles;
        this.rollup = rollup;
        this.audit = audit;
        this.claims = claims;
        this.aliases = aliases;
        this.patrons = patrons;
        this.watches = watches;
        this.statements = statements;
        this.bindings = bindings;
        this.poolMembers = poolMembers;
        this.periods = periods;
    }

    /** Merges the person into the other and returns the other. Refuses (409) anyone but a steward, a
     *  merge into the same person, and either of them retired; a refusal writes nothing. */
    @Transactional
    public Person merge(String sheetId, String user, long id, long intoId) {
        sheets.lock(sheetId, user);
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may merge people");
        }
        Person from = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person into = people.findByIdAndSheetId(intoId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no such person on the sheet"));
        if (from.getId().equals(into.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a person cannot be merged into themselves");
        }
        if (from.isRetired() || into.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a retired person cannot be merged");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Long fromId = from.getId();
        Long toId = into.getId();

        // Claims: moved in the order they were added, each listed as the other's newest so far.
        List<Claim> moved = new ArrayList<>(claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, fromId));
        moved.sort(Comparator.comparing(Claim::getId));
        long order = claims.maxListOrder(sheetId);
        for (Claim claim : moved) {
            claim.setPersonId(toId);
            claim.setListOrder(++order);
        }
        claims.saveAllAndFlush(moved);

        // Statements are carried to the other; the claims they bind stay bound, now as the other's.
        List<Statement> carried = statements.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, fromId);
        carried.forEach(s -> s.carryTo(sheetId, toId, true));
        statements.saveAllAndFlush(carried);
        bindings.deleteAll(bindings.findBySheetIdAndPersonId(sheetId, fromId));
        bindings.flush();
        if (!carried.isEmpty() || moved.stream().anyMatch(Claim::isStated)) {
            bindings.saveAndFlush(StatementBinding.ofNow(sheetId, toId, sheets.today(sheetId, user),
                    claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, toId)));
        }

        // Watchers are dropped.
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(fromId));
        watches.flush();

        // The merged name and aliases become the other's aliases.
        for (PersonAlias a : aliases.findBySheetIdOrderByIdAsc(sheetId)) {
            if (a.getPersonId().equals(fromId)) {
                a.setPersonId(toId);
            }
        }
        aliases.flush();
        aliases.saveAndFlush(new PersonAlias(sheetId, toId, from.getName()));

        // Patrons: the merged person's become the other's, and naming the merged person names the other;
        // never oneself, no repeats.
        List<Patron> links = patrons.findBySheetIdOrderByIdAsc(sheetId);
        Set<String> kept = new HashSet<>();
        for (Patron p : links) {
            if (!p.getPersonId().equals(fromId) && !p.getPatronId().equals(fromId)) {
                kept.add(p.getPersonId() + ">" + p.getPatronId());
            }
        }
        List<Patron> dropped = new ArrayList<>();
        for (Patron p : links) {
            if (!p.getPersonId().equals(fromId) && !p.getPatronId().equals(fromId)) {
                continue;
            }
            Long person = p.getPersonId().equals(fromId) ? toId : p.getPersonId();
            Long patron = p.getPatronId().equals(fromId) ? toId : p.getPatronId();
            if (person.equals(patron) || !kept.add(person + ">" + patron)) {
                dropped.add(p);
            } else {
                p.setPersonId(person);
                p.setPatronId(patron);
            }
        }
        patrons.deleteAll(dropped);
        patrons.flush();

        // Pool memberships move; shares are added where the other is already a member.
        List<PoolMember> members = poolMembers.findBySheetIdOrderByIdAsc(sheetId);
        List<PoolMember> leaving = new ArrayList<>();
        for (PoolMember m : members) {
            if (!fromId.equals(m.getPersonId())) {
                continue;
            }
            PoolMember existing = members.stream()
                    .filter(o -> toId.equals(o.getPersonId()) && Objects.equals(o.getPoolId(), m.getPoolId()))
                    .findFirst().orElse(null);
            if (existing != null) {
                existing.setShare(existing.getShare().add(m.getShare()));
                leaving.add(m);
            } else {
                m.setPersonId(toId);
            }
        }
        poolMembers.deleteAll(leaving);
        poolMembers.flush();

        // Crews: those led by the merged person are led by the other; memberships move.
        crews.merge(sheetId, fromId, toId);

        // A closed period's fixed due-total for the merged person is the other's.
        for (Period period : periods.findBySheetIdOrderByFromDateAsc(sheetId)) {
            Map<Long, BigDecimal> totals = period.getPersonTotals();
            BigDecimal total = totals.remove(fromId);
            if (total != null) {
                totals.merge(toId, total, BigDecimal::add);
            }
            BigDecimal carriedFigure = period.getPersonCarried().remove(fromId);
            if (carriedFigure != null) {
                period.getPersonCarried().merge(toId, carriedFigure, BigDecimal::add);
            }
            BigDecimal opening = period.getPersonOpening().remove(fromId);
            if (opening != null) {
                period.getPersonOpening().merge(toId, opening, BigDecimal::add);
            }
        }
        periods.flush();

        // The merged person (with their holds, grades and contact) leaves the sheet.
        people.delete(from);
        people.flush();

        audit.recordChange("PERSON_MERGED sheet=" + sheetId + " by=" + user
                + " from=" + from.getName() + " into=" + into.getName());
        rollup.recordMoves(sheetId, user, before);
        return into;
    }
}
