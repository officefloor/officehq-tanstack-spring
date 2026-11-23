package net.officefloor.hq.app.crew;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The crews on each sheet: each with a lead and its members. */
@Service
public class CrewService {

    private final CrewRepository crews;
    private final CrewMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final net.officefloor.hq.app.pool.PoolRepository pools;
    private final net.officefloor.hq.app.rollup.RollupService rollup;

    public CrewService(CrewRepository crews, CrewMemberRepository members, PersonRepository people,
            SheetService sheets, Audit audit, net.officefloor.hq.app.pool.PoolRepository pools, net.officefloor.hq.app.rollup.RollupService rollup) {
        this.rollup = rollup;
        this.pools = pools;
        this.crews = crews;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Crew> list(String sheetId) {
        return crews.findBySheetIdOrderByNameAsc(sheetId);
    }

    @Transactional(readOnly = true)
    public List<CrewMember> members(List<Crew> of) {
        if (of.isEmpty()) {
            return List.of();
        }
        return members.findByCrewIdInOrderByIdAsc(of.stream().map(Crew::getId).toList());
    }

    /** Add a crew under its (trimmed) name with a lead, a person of the sheet. A blank name, or one
     *  already used on the sheet by a crew or a pool (a crew is a pool too), is refused. Audited as CREW_ADDED. */
    @Transactional
    public Crew add(String sheetId, String user, String name, long leadId) {
        sheets.lock(sheetId, user);
        net.officefloor.hq.app.rollup.RollupService.Snapshot before = rollup.snapshot(sheetId);
        String key = name == null ? "" : name.trim();
        if (key.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A crew needs a name");
        }
        if (crews.existsBySheetIdAndName(sheetId, key)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A crew of that name already exists");
        }
        if (pools.existsBySheetIdAndName(sheetId, key)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool of that name already exists");
        }
        Person lead = person(sheetId, leadId);
        Crew saved = crews.saveAndFlush(new Crew(sheetId, key, lead.getId()));
        audit.recordOnCommit("CREW_ADDED sheet=" + sheetId + " by=" + user + " name=" + key + " lead=" + lead.getName());
        // The cuts move with it, and each person's due-total is held to the cap less their cut total.
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** Add a person of the sheet to a crew. The crew's lead, or a person already in the crew, is
     *  refused. Audited as CREW_MEMBER_ADDED. */
    @Transactional
    public CrewMember addMember(String sheetId, String user, String crewName, long personId) {
        sheets.lock(sheetId, user);
        net.officefloor.hq.app.rollup.RollupService.Snapshot before = rollup.snapshot(sheetId);
        Crew crew = crews.findBySheetIdAndName(sheetId, crewName == null ? "" : crewName.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such crew"));
        Person person = person(sheetId, personId);
        if (person.getId().equals(crew.getLeadPersonId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The lead is already in the crew");
        }
        if (members.existsByCrewIdAndPersonId(crew.getId(), person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the crew");
        }
        CrewMember saved = members.saveAndFlush(new CrewMember(crew.getId(), person.getId()));
        audit.recordOnCommit("CREW_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " crew=" + crew.getName()
                + " name=" + person.getName());
        // The cuts move with it, and each person's due-total is held to the cap less their cut total.
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** A person merged into another: crews they lead are led by the other, and their memberships
     *  move to the other (dropped where the other already leads or is in the crew). */
    @Transactional
    public void merged(long fromId, long intoId) {
        for (Crew crew : crews.findByLeadPersonId(fromId)) {
            crew.setLeadPersonId(intoId);
            crews.save(crew);
            members.findByCrewIdInOrderByIdAsc(List.of(crew.getId())).stream()
                    .filter(m -> m.getPersonId().equals(intoId)).forEach(members::delete);
        }
        crews.flush();
        members.flush();
        for (CrewMember m : members.findByPersonIdOrderByIdAsc(fromId)) {
            Crew crew = crews.findById(m.getCrewId()).orElse(null);
            if (crew == null || crew.getLeadPersonId().equals(intoId)
                    || members.existsByCrewIdAndPersonId(m.getCrewId(), intoId)) {
                members.delete(m);
            } else {
                m.setPersonId(intoId);
                members.save(m);
            }
            members.flush();
        }
    }

    /** A person moved off the sheet: their memberships are dropped (a crew they lead keeps no lead to show). */
    @Transactional
    public void removed(long personId) {
        members.deleteAll(members.findByPersonIdOrderByIdAsc(personId));
        members.flush();
    }

    private Person person(String sheetId, long personId) {
        return people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
    }
}
