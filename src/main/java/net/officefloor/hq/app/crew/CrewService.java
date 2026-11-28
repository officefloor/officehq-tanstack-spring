package net.officefloor.hq.app.crew;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's crews. A crew has a unique name and a lead, a person of the sheet, and members: other
 * people of the sheet, each at most once. A crew's due-total is its lead's and its members' due-totals
 * (as the sheet shows them) added up, an n/a due-total skipped. A crew is also shown as a pool (see
 * the pool service), so a crew's name is never a pool's.
 */
@Service
public class CrewService {

    /** A crew as shown: its lead, its members (in the order added) and its due-total. */
    public record CrewState(Crew crew, Person lead, List<Person> members, BigDecimal dueTotal) {
    }

    private final CrewRepository crews;
    private final CrewMemberRepository members;
    private final PoolRepository pools;
    private final PersonRepository people;
    private final SheetService sheets;
    private final RollupService rollup;
    private final Audit audit;

    public CrewService(CrewRepository crews, CrewMemberRepository members, PoolRepository pools,
            PersonRepository people, SheetService sheets, RollupService rollup, Audit audit) {
        this.crews = crews;
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** A sheet's crews, in the order they were added, with their lead, members and due-total. */
    @Transactional(readOnly = true)
    public List<CrewState> list(String sheetId) {
        Map<Long, Person> byId = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            byId.put(p.getId(), p);
        }
        Map<Long, RollupService.Figures> figures = rollup.snapshot(sheetId).people();
        Map<Long, List<Person>> membersOf = new LinkedHashMap<>();
        for (CrewMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            Person p = byId.get(m.getPersonId());
            if (p != null) {
                membersOf.computeIfAbsent(m.getCrewId(), k -> new ArrayList<>()).add(p);
            }
        }
        List<CrewState> out = new ArrayList<>();
        for (Crew c : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            Person lead = byId.get(c.getLeadId());
            List<Person> crewMembers = membersOf.getOrDefault(c.getId(), List.of());
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            List<Long> ids = new ArrayList<>();
            ids.add(c.getLeadId());
            crewMembers.forEach(p -> ids.add(p.getId()));
            for (Long id : ids) {
                RollupService.Figures f = figures.get(id);
                if (f != null && !RollupService.NA.equals(f.dueTotal())) {
                    total = total.add(new BigDecimal(f.dueTotal()));
                }
            }
            out.add(new CrewState(c, lead, crewMembers, total.setScale(2)));
        }
        return out;
    }

    /**
     * Add a crew (name trimmed) led by a person of the sheet; a blank name, one already a crew or a pool
     * on the sheet, or no lead is refused (409).
     */
    @Transactional
    public Crew add(String sheetId, String name, Long leadId, String by) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a crew needs a name");
        }
        sheets.load(sheetId);
        if (crews.existsBySheetIdAndName(sheetId, n)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, n + " is already a crew");
        }
        if (pools.existsBySheetIdAndName(sheetId, n)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, n + " is already a pool");
        }
        Person lead = leadId == null ? null : people.findByIdAndSheetId(leadId, sheetId).orElse(null);
        if (lead == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "choose a lead on the sheet");
        }
        // a crew is a pool with the sheet's pot: its cuts move, which the cap covers
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Crew saved = crews.saveAndFlush(new Crew(sheetId, n, lead.getId()));
        audit.change("CREW_ADDED", sheetId, by, "name", n, "lead", lead.getName());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /** Add a person to a crew; the crew's lead, a person already in it, or one not on the sheet is refused (409). */
    @Transactional
    public CrewMember addMember(String sheetId, Long crewId, Long personId, String by) {
        Crew crew = crews.findByIdAndSheetId(crewId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no such crew"));
        Person person = personId == null ? null : people.findByIdAndSheetId(personId, sheetId).orElse(null);
        if (person == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "choose a person on the sheet");
        }
        if (person.getId().equals(crew.getLeadId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, person.getName() + " leads the crew");
        }
        if (members.existsByCrewIdAndPersonId(crew.getId(), person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, person.getName() + " is already in the crew");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        CrewMember saved = members.saveAndFlush(new CrewMember(sheetId, crew.getId(), person.getId()));
        audit.change("CREW_MEMBER_ADDED", sheetId, by, "crew", crew.getName(), "name", person.getName());
        rollup.report(sheetId, by, before);
        return saved;
    }
}
