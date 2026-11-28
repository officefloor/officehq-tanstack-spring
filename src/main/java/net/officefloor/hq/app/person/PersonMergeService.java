package net.officefloor.hq.app.person;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.stream.Collectors;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.pool.PoolMember;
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
 * A steward merges one person into another on the same sheet: the merged person's claims, names,
 * patrons and pool memberships go to the other, and the merged person leaves the sheet.
 */
@Service
public class PersonMergeService {

    private final PersonRepository people;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final PersonSnapshotRepository snapshots;
    private final ClaimRepository claims;
    private final StatementRepository statements;
    private final PoolMemberRepository poolMembers;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final PeriodRepository periods;
    private final RoleService roles;
    private final RollupService rollup;
    private final Audit audit;
    private final PersonMergeRepository merges;
    private final PersonRows rows;
    private final SheetService sheets;

    public PersonMergeService(PersonRepository people, PersonPatronRepository patrons, PersonWatchRepository watches, PersonSnapshotRepository snapshots,
            ClaimRepository claims, StatementRepository statements, PoolMemberRepository poolMembers,
            CrewRepository crews, CrewMemberRepository crewMembers, PeriodRepository periods, RoleService roles, RollupService rollup, Audit audit,
            PersonMergeRepository merges, PersonRows rows, SheetService sheets) {
        this.merges = merges;
        this.rows = rows;
        this.sheets = sheets;
        this.people = people;
        this.patrons = patrons;
        this.watches = watches;
        this.snapshots = snapshots;
        this.claims = claims;
        this.statements = statements;
        this.poolMembers = poolMembers;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.periods = periods;
        this.roles = roles;
        this.rollup = rollup;
        this.audit = audit;
    }

    /**
     * Merge a person into another. Their claims move to the other (numbers and dates kept, listed as
     * the other's newest in the order they were added, each keeping any figure a statement bound); their
     * name and aliases become aliases of the other; their patrons are added to the other's (not the
     * other themselves, no repeats); anyone naming them as patron names the other instead (no repeats);
     * their pool memberships move to the other (shares added where the other is already a member).
     * Their statements go to the other (counted with theirs, the other's last statement staying the
     * other's own, or, the other having none, becoming theirs); their holds, watchers and contact are
     * dropped, and they leave the sheet. Refused
     * (409) for a user who is not a steward, the same person, or either of them retired.
     */
    @Transactional
    public Person merge(String sheetId, Long id, Long intoId, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward merges people");
        }
        Person from = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person into = intoId == null ? null : people.findByIdAndSheetId(intoId, sheetId).orElse(null);
        if (into == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "choose another person on the sheet");
        }
        if (from.getId().equals(into.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a person cannot be merged into themselves");
        }
        if (from.isRetired() || into.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a retired person cannot be merged");
        }

        // what the merged person is now, kept so the merge can be undone on the same sheet-today
        String personRows = rows.dump(from.getId());

        // claims: listed as the other's newest, in the order they were added; bound figures kept
        List<Claim> moving = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, from.getId()).stream()
                .sorted(Comparator.comparing(Claim::getId)).toList();
        String moved = moving.stream().map(c -> c.getId() + ":" + c.getListRank()).collect(Collectors.joining(","));
        Long top = claims.maxListRank(sheetId);
        long rank = top == null ? 0 : top;
        for (Claim c : moving) {
            c.moveTo(into.getId(), ++rank);
        }
        claims.saveAll(moving);

        // patrons: the merged person's own go to the other (not the other themselves, no repeats)
        Set<Long> intoPatrons = new LinkedHashSet<>();
        patrons.findByPersonIdOrderByIdAsc(into.getId()).forEach(pp -> intoPatrons.add(pp.getPatronId()));
        List<PersonPatron> fromPatrons = patrons.findByPersonIdOrderByIdAsc(from.getId());
        List<Long> added = new ArrayList<>();
        for (PersonPatron pp : fromPatrons) {
            Long patron = pp.getPatronId();
            if (!patron.equals(into.getId()) && intoPatrons.add(patron)) {
                added.add(patron);
            }
        }
        // anyone naming the merged person names the other instead (not themselves, no repeats)
        List<PersonPatron> naming = patrons.findByPatronIdOrderByIdAsc(from.getId());
        List<PersonPatron> renamed = new ArrayList<>();
        for (PersonPatron pp : naming) {
            Long person = pp.getPersonId();
            if (person.equals(from.getId()) || person.equals(into.getId())) {
                continue;
            }
            if (!patrons.existsByPersonIdAndPatronId(person, into.getId())) {
                renamed.add(new PersonPatron(person, into.getId()));
            }
        }
        patrons.deleteAll(fromPatrons);
        patrons.deleteAll(naming);
        patrons.flush();
        for (Long patron : added) {
            patrons.save(new PersonPatron(into.getId(), patron));
        }
        patrons.saveAll(renamed);

        // pool memberships: moved, shares added where the other is already a member
        for (PoolMember m : poolMembers.findByPersonIdOrderByIdAsc(from.getId())) {
            PoolMember there = poolMembers.findByPoolIdAndPersonId(m.getPoolId(), into.getId()).orElse(null);
            if (there != null) {
                there.setShare(there.getShare().add(m.getShare()));
                poolMembers.delete(m);
            } else {
                m.setPersonId(into.getId());
            }
        }
        poolMembers.flush();

        // crews: the crews they lead are led by the other (who leaves those crews' members), and their
        // memberships move to the other (dropped where the other already leads or is in the crew)
        for (Crew c : crews.findByLeadId(from.getId())) {
            c.setLeadId(into.getId());
            crewMembers.findByCrewIdAndPersonId(c.getId(), into.getId()).ifPresent(crewMembers::delete);
        }
        crews.flush();
        crewMembers.flush();
        for (CrewMember m : crewMembers.findByPersonIdOrderByIdAsc(from.getId())) {
            boolean leads = crews.findById(m.getCrewId()).map(c -> into.getId().equals(c.getLeadId())).orElse(false);
            if (leads || crewMembers.existsByCrewIdAndPersonId(m.getCrewId(), into.getId())) {
                crewMembers.delete(m);
            } else {
                m.setPersonId(into.getId());
            }
        }
        crewMembers.flush();

        // a closed period's figure for the merged person goes to the other's
        for (Period p : periods.findBySheetIdOrderByFromDateAsc(sheetId)) {
            Map<Long, BigDecimal> totals = p.getPersonTotals();
            BigDecimal theirs = totals.remove(from.getId());
            if (theirs != null) {
                totals.merge(into.getId(), theirs, BigDecimal::add);
            }
            Map<Long, BigDecimal> carried = p.getPersonCarried();
            BigDecimal theirsCarried = carried.remove(from.getId());
            if (theirsCarried != null) {
                carried.merge(into.getId(), theirsCarried, BigDecimal::add);
            }
            BigDecimal theirsOpening = p.getPersonOpenings().remove(from.getId());
            if (theirsOpening != null) {
                p.addOpening(into.getId(), theirsOpening);
            }
        }
        periods.flush();

        // statements: the other's count becomes their own plus these; their last stays their own
        statements.carry(sheetId, from.getId(), sheetId, into.getId());
        statements.deleteBySheetIdAndPersonId(sheetId, from.getId());
        watches.deleteByPersonId(from.getId());
        snapshots.deleteByPersonId(from.getId());

        // names: the merged name and aliases become the other's aliases
        List<String> names = new ArrayList<>();
        names.add(from.getName());
        names.addAll(from.getAliases());
        String fromName = from.getName();
        people.delete(from);
        people.flush();
        Set<Long> hadAliases = new HashSet<>(into.getAliasIds());
        names.forEach(into::addAlias);
        Person saved = people.saveAndFlush(into);
        String givenAliases = saved.getAliasIds().stream().filter(a -> !hadAliases.contains(a)).map(String::valueOf)
                .collect(Collectors.joining(","));
        merges.save(new PersonMerge(sheetId, from.getId(), into.getId(), fromName, by, sheets.today(sheetId),
                personRows, moved, givenAliases));

        audit.change("PERSON_MERGED", sheetId, by, "from", fromName, "into", into.getName());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Undo the last merge into a person: on the same sheet-today it was made, the steward who made it
     * brings the merged person back at the end of the list, as they were, with the claims that came
     * from them and are still the other's (their numbers and status as they are now, listed as they
     * were), and their own aliases, which the other loses. Patron, pool, crew, period and statement
     * changes stay. Refused (409) for anyone else, on any later day, for a person with no merge to
     * undo (none, or the last already undone), or when the merged person's name is in use again.
     */
    @Transactional
    public void undo(String sheetId, Long id, String by) {
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward undoes a merge");
        }
        Person into = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        PersonMerge merge = merges.findFirstBySheetIdAndIntoIdOrderByIdDesc(sheetId, into.getId())
                .filter(m -> !m.isUndone())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no merge to undo"));
        if (!merge.getBy().equals(by)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only the steward who merged undoes the merge");
        }
        if (!merge.getMadeOn().equals(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a merge is undone only on the day it was made");
        }
        if (people.existsById(merge.getFromId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the merged person is already back");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);

        // the other loses the names the merge gave them
        Set<Long> given = ids(merge.getAliasIds());
        into.removeAliases(given);
        Person savedInto = people.saveAndFlush(into);

        // the merged person's name must be free again
        String name = merge.getFromName();
        if (people.existsBySheetIdAndNameIgnoreCase(sheetId, name) || people.aliasInUse(sheetId, name, null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the merged person's name is in use");
        }

        // the merged person is back, at the end of the list
        long position = people.nextPosition(sheetId);
        rows.restore(merge.getPersonRows());
        people.setPosition(merge.getFromId(), position);
        Person back = people.findById(merge.getFromId()).orElseThrow();
        if (back.getContact() != null && people.existsBySheetIdAndContactAndIdNot(sheetId, back.getContact(), back.getId())) {
            back.setContact(null);
            people.saveAndFlush(back);
        }

        // the claims that came from them, where they are still the other's
        List<Claim> returning = new ArrayList<>();
        for (String entry : merge.getClaims().split(",")) {
            if (entry.isBlank()) {
                continue;
            }
            String[] parts = entry.split(":");
            Long claimId = Long.valueOf(parts[0]);
            long rank = Long.parseLong(parts[1]);
            claims.findById(claimId)
                    .filter(c -> sheetId.equals(c.getSheetId()) && savedInto.getId().equals(c.getPersonId()))
                    .ifPresent(c -> {
                        c.moveTo(back.getId(), rank);
                        returning.add(c);
                    });
        }
        claims.saveAll(returning);
        claims.flush();

        merge.markUndone();
        merges.save(merge);

        audit.change("PERSON_MERGE_UNDONE", sheetId, by, "name", back.getName(), "from", savedInto.getName());
        rollup.report(sheetId, by, before);
    }

    private static Set<Long> ids(String joined) {
        Set<Long> ids = new HashSet<>();
        for (String s : joined.split(",")) {
            if (!s.isBlank()) {
                ids.add(Long.valueOf(s.trim()));
            }
        }
        return ids;
    }
}
