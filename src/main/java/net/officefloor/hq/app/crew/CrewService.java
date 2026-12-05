package net.officefloor.hq.app.crew;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A sheet's crews: a unique, non-blank name and a lead chosen from the sheet's people, with members
 * added one at a time. The lead, or a person already in the crew, cannot be added as a member.
 * A crew is also a pool (see the pool service), so a crew cannot take a pool's name.
 */
@Service
public class CrewService {

    /** A crew member as the screen shows it. */
    public record MemberSummary(long personId, String name) {
    }

    /** A crew with its lead and members (in the order added); a lead no longer on the sheet (moved
     *  away) leaves leadId null and lead blank, the crew staying with its members. */
    public record CrewSummary(long id, String name, Long leadId, String lead, List<MemberSummary> members) {
    }

    private final CrewRepository crews;
    private final CrewMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final PoolRepository pools;
    private final Audit audit;

    public CrewService(CrewRepository crews, CrewMemberRepository members, PersonRepository people,
            SheetService sheets, SheetRepository sheetRows, PoolRepository pools, Audit audit) {
        this.pools = pools;
        this.crews = crews;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /** The sheet's crews, in the order they were added, each with its lead and members. */
    @Transactional
    public List<CrewSummary> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        List<Crew> all = crews.findBySheetIdOrderByIdAsc(sheetId);
        if (all.isEmpty()) {
            return List.of();
        }
        Map<Long, Person> byId = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<MemberSummary>> byCrew = new LinkedHashMap<>();
        for (Crew c : all) {
            byCrew.put(c.getId(), new ArrayList<>());
        }
        for (CrewMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            Person p = byId.get(m.getPersonId());
            List<MemberSummary> list = byCrew.get(m.getCrewId());
            if (p != null && list != null) {
                list.add(new MemberSummary(p.getId(), p.getName()));
            }
        }
        List<CrewSummary> out = new ArrayList<>();
        for (Crew c : all) {
            Person lead = byId.get(c.getLeadId());
            out.add(new CrewSummary(c.getId(), c.getName(), lead == null ? null : lead.getId(),
                    lead == null ? "" : lead.getName(), byCrew.get(c.getId())));
        }
        return out;
    }

    /** Add a crew (name trimmed) led by a person; refused (422) when blank or too long, (409) when the name is taken by a crew or a pool, (404) when the lead is not on the sheet. */
    @Transactional
    public Crew add(String sheetId, String user, String name, long leadId) {
        String text = name == null ? "" : name.trim();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A crew needs a name.");
        }
        if (text.length() > 200) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "The crew name is too long.");
        }
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Person lead = people.findByIdAndSheetId(leadId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person."));
        if (crews.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A crew already has that name.");
        }
        if (pools.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool already has that name.");
        }
        Crew saved;
        try {
            saved = crews.saveAndFlush(new Crew(sheetId, text, lead.getId()));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A crew already has that name.");
        }
        audit.change("CREW_ADDED", sheetId, user, "name=" + saved.getName() + " lead=" + lead.getName());
        return saved;
    }

    /** Add a person to a crew; refused (409) for the crew's lead or a person already in it, (404) when the crew or person is not on the sheet. */
    @Transactional
    public void addMember(String sheetId, String user, long crewId, long personId) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Crew crew = crews.findByIdAndSheetId(crewId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such crew."));
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person."));
        if (person.getId().equals(crew.getLeadId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The lead is already in the crew.");
        }
        if (members.existsByCrewIdAndPersonId(crew.getId(), person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the crew.");
        }
        try {
            members.saveAndFlush(new CrewMember(sheetId, crew.getId(), person.getId()));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the crew.");
        }
        audit.change("CREW_MEMBER_ADDED", sheetId, user, "crew=" + crew.getName() + " name=" + person.getName());
    }
}
