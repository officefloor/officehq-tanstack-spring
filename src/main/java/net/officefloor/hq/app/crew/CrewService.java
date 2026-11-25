package net.officefloor.hq.app.crew;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's crews: each with a lead and members, all people of the sheet. */
@Service
public class CrewService {

    /** A crew as listed: its lead (null when it has none) and its members (in the order added). */
    public record CrewLine(Crew crew, Person lead, List<Person> members) {}

    private final CrewRepository crews;
    private final CrewMemberRepository members;
    private final PersonRepository people;
    private final PoolRepository pools;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public CrewService(CrewRepository crews, CrewMemberRepository members, PersonRepository people,
                       PoolRepository pools, SheetService sheets, Audit audit, RollupService rollup) {
        this.rollup = rollup;
        this.pools = pools;
        this.crews = crews;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional
    public List<CrewLine> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<CrewMember>> byCrew = members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(CrewMember::getCrewId));
        return crews.findBySheetIdOrderByIdAsc(sheetId).stream()
                .map(c -> new CrewLine(c, c.getLeadPersonId() == null ? null : byId.get(c.getLeadPersonId()),
                        byCrew.getOrDefault(c.getId(), List.of()).stream()
                                .map(m -> byId.get(m.getPersonId())).filter(p -> p != null).toList()))
                .toList();
    }

    /** Adds a crew (name trimmed) led by a person of the sheet; refused (400) when the name is blank,
     *  (404) for no such person and (409) when the name is taken by a crew or a pool. */
    @Transactional
    public Crew add(String sheetId, String user, String name, Long leadId) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a crew name is required");
        }
        if (leadId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a crew lead is required");
        }
        sheets.lock(sheetId, user);
        Person lead = people.findByIdAndSheetId(leadId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (crews.existsBySheetIdAndName(sheetId, n)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that crew already exists");
        }
        if (pools.existsBySheetIdAndName(sheetId, n)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a pool has that name");
        }
        // A crew is also a pool: its cuts count under the cap, so the change can move the rollup.
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Crew saved;
        try {
            saved = crews.saveAndFlush(new Crew(sheetId, n, lead.getId()));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "crew added meanwhile; try again");
        }
        audit.recordChange("CREW_ADDED sheet=" + sheetId + " by=" + user + " name=" + saved.getName()
                + " lead=" + lead.getName());
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Adds a person to a crew; refused (409) when the person is the crew's lead or already in it. */
    @Transactional
    public CrewMember addMember(String sheetId, String user, long crewId, Long personId) {
        if (personId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "choose a person");
        }
        sheets.lock(sheetId, user);
        Crew crew = crews.findById(crewId).filter(c -> c.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such crew"));
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (personId.equals(crew.getLeadPersonId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the lead is not a member of their crew");
        }
        if (members.existsByCrewIdAndPersonId(crewId, personId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that person is already in the crew");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        CrewMember saved;
        try {
            saved = members.saveAndFlush(new CrewMember(sheetId, crewId, personId));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "member added meanwhile; try again");
        }
        audit.recordChange("CREW_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " crew=" + crew.getName()
                + " name=" + person.getName());
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** A person merged into another: crews they lead are led by the other, and their memberships
     *  move to the other (dropped where the other already is in the crew or leads it). */
    public void merge(String sheetId, Long fromId, Long toId) {
        List<Crew> all = crews.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Crew> byId = all.stream().collect(Collectors.toMap(Crew::getId, Function.identity()));
        for (Crew c : all) {
            if (fromId.equals(c.getLeadPersonId())) {
                c.setLeadPersonId(toId);
            }
        }
        crews.flush();
        List<CrewMember> ms = members.findBySheetIdOrderByIdAsc(sheetId);
        List<CrewMember> dropped = new java.util.ArrayList<>();
        for (CrewMember m : ms) {
            Long crewLead = byId.get(m.getCrewId()).getLeadPersonId();
            boolean toIn = ms.stream().anyMatch(o -> o != m && !dropped.contains(o)
                    && o.getCrewId().equals(m.getCrewId()) && toId.equals(o.getPersonId()));
            if (fromId.equals(m.getPersonId())) {
                if (toIn || toId.equals(crewLead)) {
                    dropped.add(m);
                } else {
                    m.setPersonId(toId);
                }
            } else if (toId.equals(m.getPersonId()) && toId.equals(crewLead)) {
                dropped.add(m);
            }
        }
        members.deleteAll(dropped);
        members.flush();
    }

    /** Whether the person leads a crew of the sheet. */
    public boolean leadsCrew(String sheetId, Long personId) {
        return crews.existsBySheetIdAndLeadPersonId(sheetId, personId);
    }

    /** A person leaving the sheet: the crews they lead are left without a lead. */
    public void dropLead(String sheetId, Long personId) {
        for (Crew c : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            if (personId.equals(c.getLeadPersonId())) {
                c.setLeadPersonId(null);
            }
        }
        crews.flush();
    }

    /** A person leaving the sheet: their crew memberships are dropped. */
    public void dropMemberships(String sheetId, Long personId) {
        members.deleteAll(members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(m -> personId.equals(m.getPersonId())).toList());
        members.flush();
    }
}
