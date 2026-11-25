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
 * Merging a person into another on the same sheet (a steward only). The merged person's claims move to
 * the other (numbers and dates kept, listed after the other's claims in the order they were added, each
 * keeping any figure a statement bound it to); their statements are carried to the other (who counts
 * them with their own, their last statement staying their own, or, having none, becoming the merged
 * person's last); their name and aliases become aliases of the other; their
 * patrons are added to the other's (never the other themselves, no repeats); anyone naming them as patron
 * names the other instead (no repeats); their pool memberships move to the other (shares added where the
 * other is already a member); a closed period's fixed due-total for them is added to the other's. Their
 * holds, watchers and contact are dropped, and they leave the sheet (kept parked, with their grades
 * and terms, so the steward who merged them can undo the last merge into the other on the same
 * sheet-today: they come back at the end of the list with the claims and aliases that came from them).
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
    private final PersonMergeRepository merges;

    public PersonMergeService(PersonRepository people, SheetService sheets, RoleService roles, RollupService rollup,
            Audit audit, ClaimRepository claims, PersonAliasRepository aliases, PatronRepository patrons,
            PersonWatchRepository watches, StatementRepository statements, StatementBindingRepository bindings,
            PoolMemberRepository poolMembers, PeriodRepository periods,
            net.officefloor.hq.app.crew.CrewService crews, PersonMergeRepository merges) {
        this.crews = crews;
        this.merges = merges;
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
        Sheet here = sheets.lock(sheetId, user);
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
        PersonMerge record = new PersonMerge(sheetId, fromId, toId, from.getName(), user, here.getToday(),
                PARKED + fromId);
        record.setClaimIds(moved.stream().map(Claim::getId).toList());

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
        List<Long> ownAliases = new ArrayList<>();
        for (PersonAlias a : aliases.findBySheetIdOrderByIdAsc(sheetId)) {
            if (a.getPersonId().equals(fromId)) {
                a.setPersonId(toId);
                ownAliases.add(a.getId());
            }
        }
        aliases.flush();
        record.setAliasIds(ownAliases);
        record.setNameAliasId(aliases.saveAndFlush(new PersonAlias(sheetId, toId, from.getName())).getId());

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

        // The merged person leaves the sheet (their holds and contact dropped), parked on a sheet of their
        // own with their grades and terms until the merge is undone.
        sheets.load(record.getParkedSheetId(), user);
        from.park(record.getParkedSheetId());
        people.saveAndFlush(from);
        merges.saveAndFlush(record);

        audit.recordChange("PERSON_MERGED sheet=" + sheetId + " by=" + user
                + " from=" + from.getName() + " into=" + into.getName());
        rollup.recordMoves(sheetId, user, before);
        return into;
    }

    /** Undoes the last merge into the person and returns the person merged: only the steward who made
     *  it, on the same sheet-today (409 otherwise, and for a person with no merge to undo, writing
     *  nothing). The merged person comes back at the end of the list, with the claims that came from
     *  them (as they are now) and their own aliases, which leave the other's; the alias their name
     *  became is dropped. Patron, pool, crew, statement and period changes stay. */
    @Transactional
    public Person undo(String sheetId, String user, long id) {
        Sheet here = sheets.lock(sheetId, user);
        if (!roles.isSteward(sheetId, user)) {
            throw conflict("only a steward may undo a merge");
        }
        Person into = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Long intoId = into.getId();
        PersonMerge last = merges.findFirstBySheetIdAndIntoIdOrderByIdDesc(sheetId, intoId)
                .filter(m -> !m.isUndone())
                .orElseThrow(() -> conflict("no merge into the person to undo"));
        if (!last.getMergedBy().equals(user)) {
            throw conflict("only the steward who made the merge may undo it");
        }
        if (!last.getMergedOn().equals(here.getToday())) {
            throw conflict("a merge can only be undone on the day it was made");
        }
        Person from = people.findByIdAndSheetId(last.getFromId(), last.getParkedSheetId())
                .orElseThrow(() -> conflict("the merged person is no longer kept"));
        String name = from.getName().strip();
        Long nameAliasId = last.getNameAliasId();
        if (people.existsBySheetIdAndNameIgnoreCase(sheetId, name)
                || aliases.findBySheetIdOrderByIdAsc(sheetId).stream()
                        .anyMatch(a -> !a.getId().equals(nameAliasId) && a.getAlias().strip().equalsIgnoreCase(name))) {
            throw conflict("the merged person's name is in use on the sheet");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Long fromId = from.getId();

        // The alias their name became is dropped; their own aliases leave the other's.
        if (nameAliasId != null) {
            aliases.findById(nameAliasId)
                    .filter(a -> sheetId.equals(a.getSheetId()) && intoId.equals(a.getPersonId()))
                    .ifPresent(aliases::delete);
            aliases.flush();
        }
        List<PersonAlias> own = aliases.findAllById(last.getAliasIds()).stream()
                .filter(a -> sheetId.equals(a.getSheetId()) && intoId.equals(a.getPersonId())).toList();
        own.forEach(a -> a.setPersonId(fromId));
        aliases.saveAllAndFlush(own);

        // The person is back at the end of the list.
        from.unpark(sheetId, people.maxPosition(sheetId) + 1);
        people.saveAndFlush(from);

        // The claims that came from them, as they are now, are theirs again.
        List<Claim> back = claims.findAllById(last.getClaimIds()).stream()
                .filter(c -> sheetId.equals(c.getSheetId()) && intoId.equals(c.getPersonId())).toList();
        back.forEach(c -> c.setPersonId(fromId));
        claims.saveAllAndFlush(back);

        last.markUndone();
        merges.saveAndFlush(last);

        audit.recordChange("PERSON_MERGE_UNDONE sheet=" + sheetId + " by=" + user
                + " name=" + from.getName() + " from=" + into.getName());
        rollup.recordMoves(sheetId, user, before);
        return from;
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }

    /** The prefix of the sheet a merged person is parked on (not a sheet id a user can load). */
    private static final String PARKED = "~merged-";
}
