package net.officefloor.hq.app.crews;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.pools.PoolRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's crews: each a unique, non-blank name with a lead chosen from the sheet's people, and members added from
 * the crew's row (never the lead, nor a person already in the crew). The crew's due-total — the lead's and members'
 * due-totals added up, n/a skipped — is worked out on the screen from the people's own due-totals. A crew is also a
 * pool (see {@code PoolService}), so a crew cannot take a pool's name.
 */
@Service
public class CrewService {

    /** A person in a crew: their id and name. */
    public record PersonRef(long id, String name) {}

    /** A crew: its lead (null when no longer on the sheet) and its members in the order they were added. */
    public record CrewView(long id, String name, PersonRef lead, List<PersonRef> members) {}

    private final CrewRepository crews;
    private final CrewMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final PoolRepository pools;

    public CrewService(CrewRepository crews, CrewMemberRepository members, PersonRepository people,
                       SheetService sheets, ApplicationEventPublisher events, PoolRepository pools) {
        this.pools = pools;
        this.crews = crews;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.events = events;
    }

    /** The sheet's crews, in the order they were added, each with its members (those still on the sheet). */
    @Transactional(readOnly = true)
    public List<CrewView> list(String sheetId) {
        List<Crew> all = crews.findBySheetIdOrderByIdAsc(sheetId);
        if (all.isEmpty()) return List.of();
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<CrewMember>> byCrew = members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(CrewMember::getCrewId));
        List<CrewView> out = new ArrayList<>();
        for (Crew c : all) {
            Person lead = byId.get(c.getLeadId());
            List<PersonRef> listed = new ArrayList<>();
            for (CrewMember m : byCrew.getOrDefault(c.getId(), List.of())) {
                Person p = byId.get(m.getPersonId());
                if (p != null && !p.getId().equals(c.getLeadId())) listed.add(new PersonRef(p.getId(), p.getName()));
            }
            out.add(new CrewView(c.getId(), c.getName(), lead == null ? null : new PersonRef(lead.getId(), lead.getName()),
                    listed));
        }
        return out;
    }

    /** Add a crew (name trimmed) led by a person on the sheet; refused (400, nothing written) when the name is blank,
     *  (404) when the lead is not on the sheet, (409) when the sheet already has a crew by that name. */
    @Transactional
    public Crew add(String sheetId, String user, String name, long leadId) {
        String text = name == null ? "" : name.trim();
        if (text.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a crew's name cannot be blank");
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        Person lead = person(sheetId, leadId);
        if (crews.existsBySheetIdAndName(sheetId, text) || pools.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet already has a crew or pool by that name");
        }
        Crew saved = crews.saveAndFlush(new Crew(sheetId, text, lead.getId()));
        events.publishEvent(CrewChanged.added(user, saved, lead.getName()));
        return saved;
    }

    /** Add a person on the sheet to a crew; refused (404/409, nothing written) when the crew or person is not on the
     *  sheet, the person is the crew's lead, or already in the crew. */
    @Transactional
    public void addMember(String sheetId, String user, String crewName, long personId) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        Crew crew = crews.findBySheetIdAndName(sheetId, crewName == null ? "" : crewName.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such crew"));
        Person person = person(sheetId, personId);
        if (crew.getLeadId().equals(person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person leads the crew");
        }
        if (members.existsByCrewIdAndPersonId(crew.getId(), person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person is already in the crew");
        }
        members.saveAndFlush(new CrewMember(sheetId, crew.getId(), person.getId()));
        events.publishEvent(CrewChanged.memberAdded(user, crew, person.getName()));
    }

    private Person person(String sheetId, long id) {
        return people.findById(id).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
    }
}
