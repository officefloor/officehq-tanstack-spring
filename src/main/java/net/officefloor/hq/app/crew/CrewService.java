package net.officefloor.hq.app.crew;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's crews: each has a name (unique on the sheet, not blank), a lead chosen from the people,
 * and members (people other than the lead, each at most once). A crew's due-total is the lead's and
 * the members' due-totals added up, n/a skipped; the screen adds them from the people's due-totals.
 * A crew is also shown as a pool (see PoolService), so a crew may not take a pool's name.
 */
@Service
public class CrewService {

    /** A person in a crew: their id and name. */
    public record CrewPersonView(Long personId, String name) {
    }

    /** A crew: its name, lead and members (in the order they were added). */
    public record CrewView(String name, CrewPersonView lead, List<CrewPersonView> members) {
    }

    private final CrewRepository crews;
    private final CrewMemberRepository members;
    private final PersonRepository people;
    private final PoolRepository pools;
    private final SheetService sheets;
    private final Audit audit;

    public CrewService(CrewRepository crews, CrewMemberRepository members, PersonRepository people,
            PoolRepository pools, SheetService sheets, Audit audit) {
        this.pools = pools;
        this.crews = crews;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's crews, in the order they were added. */
    @Transactional(readOnly = true)
    public List<CrewView> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        List<Crew> all = crews.findBySheetIdOrderByIdAsc(sheet);
        Map<Long, String> names = people.findBySheetIdOrderByPositionAscIdAsc(sheet).stream()
                .collect(Collectors.toMap(Person::getId, Person::getName));
        Map<Long, List<CrewMember>> byCrew = members.findByCrewIdInOrderByIdAsc(all.stream().map(Crew::getId).toList())
                .stream().collect(Collectors.groupingBy(CrewMember::getCrewId));
        List<CrewView> out = new ArrayList<>();
        for (Crew c : all) {
            List<CrewPersonView> ms = byCrew.getOrDefault(c.getId(), List.of()).stream()
                    .map(m -> new CrewPersonView(m.getPersonId(), names.getOrDefault(m.getPersonId(), "")))
                    .toList();
            out.add(new CrewView(c.getName(), new CrewPersonView(c.getLeadId(), names.getOrDefault(c.getLeadId(), "")), ms));
        }
        return out;
    }

    /** Adds a crew (spaces around its name removed) led by a person, writing CREW_ADDED; a blank or taken name is refused. */
    @Transactional
    public Crew add(String sheet, String user, String name, Long leadId) {
        sheets.today(sheet); // refuses an unknown sheet
        String n = name == null ? "" : name.strip();
        if (n.isEmpty()) {
            throw new CrewRefusedException("A crew name may not be blank");
        }
        if (crews.existsBySheetIdAndName(sheet, n)) {
            throw new CrewRefusedException(n + " is already a crew");
        }
        if (pools.existsBySheetIdAndName(sheet, n)) {
            throw new CrewRefusedException(n + " is already a pool");
        }
        if (leadId == null) {
            throw new CrewRefusedException("Choose a lead");
        }
        Person lead = people.findByIdAndSheetId(leadId, sheet)
                .orElseThrow(() -> new CrewRefusedException("No such person"));
        Crew saved = crews.saveAndFlush(new Crew(sheet, n, lead.getId()));
        audit.recordOnCommit("CREW_ADDED sheet=" + sheet + " by=" + user.strip() + " name=" + n + " lead=" + lead.getName());
        return saved;
    }

    /** Adds a member to a crew, writing CREW_MEMBER_ADDED; the lead, or a person already in the crew, is refused. */
    @Transactional
    public void addMember(String sheet, String user, String crewName, Long personId) {
        sheets.today(sheet); // refuses an unknown sheet
        Crew crew = crews.findBySheetIdAndName(sheet, crewName == null ? "" : crewName.strip())
                .orElseThrow(() -> new CrewRefusedException("No such crew"));
        if (personId == null) {
            throw new CrewRefusedException("Choose a person");
        }
        Person person = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new CrewRefusedException("No such person"));
        if (person.getId().equals(crew.getLeadId())) {
            throw new CrewRefusedException(person.getName() + " leads " + crew.getName());
        }
        if (members.existsByCrewIdAndPersonId(crew.getId(), person.getId())) {
            throw new CrewRefusedException(person.getName() + " is already in " + crew.getName());
        }
        members.saveAndFlush(new CrewMember(crew.getId(), person.getId()));
        audit.recordOnCommit("CREW_MEMBER_ADDED sheet=" + sheet + " by=" + user.strip() + " crew=" + crew.getName()
                + " name=" + person.getName());
    }

    /**
     * A person merged into another: the crews they lead are led by the other (who leaves those crews'
     * members), and their memberships pass to the other (dropped where the other already leads or is in
     * that crew).
     */
    @Transactional
    public void merge(Long fromId, Long intoId) {
        for (Crew c : crews.findByLeadIdOrderByIdAsc(fromId)) {
            c.leadBy(intoId);
            members.findByCrewIdInOrderByIdAsc(List.of(c.getId())).stream()
                    .filter(m -> m.getPersonId().equals(intoId))
                    .forEach(members::delete);
        }
        crews.flush();
        members.flush();
        for (CrewMember m : members.findByPersonIdOrderByIdAsc(fromId)) {
            Crew c = crews.findById(m.getCrewId()).orElse(null);
            if (c == null || c.getLeadId().equals(intoId) || members.existsByCrewIdAndPersonId(c.getId(), intoId)) {
                members.delete(m);
            } else {
                m.moveTo(intoId);
            }
        }
        members.flush();
    }

    /** A person leaves the sheet: their memberships are dropped, and so are the crews they lead. */
    @Transactional
    public void leave(Long personId) {
        members.deleteAll(members.findByPersonIdOrderByIdAsc(personId));
        members.flush();
        List<Crew> led = crews.findByLeadIdOrderByIdAsc(personId);
        if (!led.isEmpty()) {
            members.deleteAll(members.findByCrewIdInOrderByIdAsc(led.stream().map(Crew::getId).toList()));
            members.flush();
            crews.deleteAll(led);
            crews.flush();
        }
    }
}
