package net.officefloor.hq.app.crew;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's crews, each (trimmed) name at most once, with a lead chosen from the sheet's
 * people, and their members: a person at most once per crew, never its lead. A crew's due-total
 * (its lead's and members' due-totals added up) is worked out where the due-totals are, on screen.
 * Each crew is also a pool (see {@code PoolService}), so no crew takes a pool's name.
 */
@Service
public class CrewService {

    /** A person as shown in a crew: their id and current name. */
    public record PersonLine(Long id, String name) {}

    /** A crew as shown: its lead and its members, in the order added. */
    public record CrewLine(Long id, String name, PersonLine lead, List<PersonLine> members) {}

    private final CrewRepository crews;
    private final PoolRepository pools;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public CrewService(CrewRepository crews, PoolRepository pools, PersonRepository people, SheetService sheets,
                       Audit audit, RollupService rollup) {
        this.rollup = rollup;
        this.crews = crews;
        this.pools = pools;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<CrewLine> list(String sheetId) {
        sheets.get(sheetId);
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        return crews.findBySheetIdOrderByIdAsc(sheetId).stream().map(c -> line(c, byId)).toList();
    }

    private static CrewLine line(Crew crew, Map<Long, Person> byId) {
        return new CrewLine(crew.getId(), crew.getName(), personLine(crew.getLeadId(), byId),
                crew.getMembers().stream().map(m -> personLine(m.getPersonId(), byId)).toList());
    }

    private static PersonLine personLine(Long id, Map<Long, Person> byId) {
        Person p = byId.get(id);
        return new PersonLine(id, p == null ? "" : p.getName());
    }

    /** Adds a crew (name trimmed) led by the person; a name already on the sheet, as a crew or a pool, is refused. */
    @Transactional
    public CrewLine add(String sheetId, String user, String name, Long leadId) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String key = name.strip();
        Person lead = person(sheetId, leadId);
        if (crews.existsBySheetIdAndName(sheetId, key)) {
            throw new DuplicateCrewException(key + " is already a crew");
        }
        if (pools.existsBySheetIdAndName(sheetId, key)) {
            throw new DuplicateCrewException(key + " is already a pool");
        }
        Crew saved = crews.saveAndFlush(new Crew(sheetId, key, leadId));
        audit.recordOnCommit("CREW_ADDED sheet=" + sheetId + " by=" + user.strip() + " name=" + key
                + " lead=" + lead.getName());
        rollup.recordChanges(sheetId, user, before);
        return lineOf(sheetId, saved.getId());
    }

    /** Adds the person to the crew; its lead, or a person already in it, is refused. */
    @Transactional
    public CrewLine addMember(String sheetId, String user, String crewName, Long personId) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String key = crewName.strip();
        Crew crew = crews.findBySheetIdAndName(sheetId, key).orElseThrow(() -> new CrewNotFoundException(sheetId, key));
        Person person = person(sheetId, personId);
        if (personId.equals(crew.getLeadId())) {
            throw new DuplicateCrewException(person.getName() + " leads crew " + crew.getName());
        }
        if (crew.getMembers().stream().anyMatch(m -> personId.equals(m.getPersonId()))) {
            throw new DuplicateCrewException(person.getName() + " is already in crew " + crew.getName());
        }
        crew.getMembers().add(new CrewMember(personId));
        Crew saved = crews.saveAndFlush(crew);
        audit.recordOnCommit("CREW_MEMBER_ADDED sheet=" + sheetId + " by=" + user.strip() + " crew=" + crew.getName()
                + " name=" + person.getName());
        rollup.recordChanges(sheetId, user, before);
        return lineOf(sheetId, saved.getId());
    }

    private Person person(String sheetId, Long personId) {
        return people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
    }

    private CrewLine lineOf(String sheetId, Long crewId) {
        return list(sheetId).stream().filter(l -> l.id().equals(crewId)).findFirst().orElseThrow();
    }
}
