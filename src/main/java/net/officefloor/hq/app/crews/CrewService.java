package net.officefloor.hq.app.crews;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.pools.PoolRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's crews. A crew's name is trimmed, not blank (400) and used once on a sheet (409); its
 * lead is a person of the sheet. A member is a person of the sheet, neither the crew's lead nor
 * already in the crew (409). A person may be in, or lead, several crews. The crew's due-total (the
 * lead's and the members' due-totals added up, n/a skipped) is worked by the screen from the
 * people's due-totals as it shows them. A crew's name is not a pool's (409): a crew is also shown
 * as a pool (see the pool service).
 */
@Service
public class CrewService {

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

    @Transactional(readOnly = true)
    public List<CrewView> views(String sheetId) {
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<CrewView.Person>> byCrew = new HashMap<>();
        for (CrewMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            Person p = byId.get(m.getPersonId());
            if (p != null) {
                byCrew.computeIfAbsent(m.getCrewId(), k -> new ArrayList<>())
                        .add(new CrewView.Person(p.getId(), p.getName()));
            }
        }
        List<CrewView> out = new ArrayList<>();
        for (Crew crew : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            Person lead = byId.get(crew.getLeadPersonId());
            out.add(new CrewView(crew.getId(), crew.getName(),
                    lead == null ? null : new CrewView.Person(lead.getId(), lead.getName()),
                    byCrew.getOrDefault(crew.getId(), List.of())));
        }
        return out;
    }

    @Transactional
    public Crew add(String sheetId, String user, String name, Long leadId) {
        String text = name == null ? "" : name.strip();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a crew's name cannot be blank");
        }
        if (leadId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "choose the crew's lead");
        }
        sheets.lock(sheetId);
        Person lead = people.findByIdAndSheetId(leadId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (crews.existsBySheetIdAndName(sheetId, text)) {
            throw nameUsed();
        }
        if (pools.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a pool by that name is already on the sheet");
        }
        Crew added;
        try {
            added = crews.saveAndFlush(new Crew(sheetId, text, lead.getId()));
        } catch (DataIntegrityViolationException raced) {
            throw nameUsed();
        }
        audit.recordOnCommit("CREW_ADDED sheet=" + sheetId + " by=" + user + " name=" + added.getName()
                + " lead=" + lead.getName());
        return added;
    }

    @Transactional
    public CrewMember addMember(String sheetId, String user, Long crewId, Long personId) {
        if (personId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "choose a person");
        }
        sheets.lock(sheetId);
        Crew crew = crews.findById(crewId).filter(c -> c.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such crew"));
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (person.getId().equals(crew.getLeadPersonId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person leads the crew");
        }
        if (members.existsByCrewIdAndPersonId(crew.getId(), person.getId())) {
            throw alreadyIn();
        }
        CrewMember added;
        try {
            added = members.saveAndFlush(new CrewMember(sheetId, crew.getId(), person.getId()));
        } catch (DataIntegrityViolationException raced) {
            throw alreadyIn();
        }
        audit.recordOnCommit("CREW_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " crew=" + crew.getName()
                + " name=" + person.getName());
        return added;
    }

    /**
     * A person merged into another: the crews they lead are led by the other (who leaves those
     * crews' members), and their memberships move to the other, dropped where the other is
     * already in the crew or leads it.
     */
    @Transactional
    public void mergeInto(String sheetId, Long fromId, Long toId) {
        List<Crew> all = crews.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Crew> crewById = all.stream().collect(Collectors.toMap(Crew::getId, Function.identity()));
        for (Crew crew : all) {
            if (fromId.equals(crew.getLeadPersonId())) {
                crew.setLeadPersonId(toId);
            }
        }
        crews.flush();
        List<CrewMember> list = members.findBySheetIdOrderByIdAsc(sheetId);
        Set<Long> toIn = new HashSet<>();
        for (CrewMember m : list) {
            if (toId.equals(m.getPersonId())) {
                toIn.add(m.getCrewId());
            }
        }
        for (CrewMember m : list) {
            Crew crew = crewById.get(m.getCrewId());
            boolean leads = crew != null && toId.equals(crew.getLeadPersonId());
            if (toId.equals(m.getPersonId())) {
                if (leads) {
                    members.delete(m);
                }
            } else if (fromId.equals(m.getPersonId())) {
                if (leads || !toIn.add(m.getCrewId())) {
                    members.delete(m);
                } else {
                    m.setPersonId(toId);
                }
            }
        }
        members.flush();
    }

    /**
     * A person leaving the sheet: their memberships go; a crew they lead stays, with its other
     * members, shown with no lead.
     */
    @Transactional
    public void personLeaves(String sheetId, Long personId) {
        members.deleteAll(members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(m -> personId.equals(m.getPersonId())).toList());
        members.flush();
        for (Crew crew : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            if (personId.equals(crew.getLeadPersonId())) {
                crew.setLeadPersonId(null);
                crews.save(crew);
            }
        }
        crews.flush();
    }

    private static ResponseStatusException nameUsed() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "a crew by that name is already on the sheet");
    }

    private static ResponseStatusException alreadyIn() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "the person is already in the crew");
    }
}
