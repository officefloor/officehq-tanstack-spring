package net.officefloor.hq.app.crew;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CrewService {

    /** A crew member as listed: the person and their name. */
    public record Member(Long personId, String name) {
    }

    /** A crew as listed: its name, its lead (null when no longer on the sheet), its members in the
     *  order they joined, and its due-total: the lead's and the members' due-totals added up, skipping
     *  any that is n/a. */
    public record Listed(String name, Long leadId, String lead, List<Member> members, BigDecimal dueTotal) {
    }

    private final CrewRepository crews;
    private final CrewMemberRepository members;
    private final PoolRepository pools;
    private final PersonRepository people;
    private final SheetService sheets;
    private final RollupService rollup;
    private final ViewerGuard viewers;
    private final Audit audit;

    public CrewService(CrewRepository crews, CrewMemberRepository members, PoolRepository pools, PersonRepository people,
            SheetService sheets, RollupService rollup, ViewerGuard viewers, Audit audit) {
        this.crews = crews;
        this.members = members;
        this.pools = pools;
        this.people = people;
        this.sheets = sheets;
        this.rollup = rollup;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** The sheet's crews in the order they were added, each with its lead, members and due-total. */
    @Transactional(readOnly = true)
    public List<Listed> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        Map<Long, Person> byId = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, RollupService.Figures> figures = rollup.capture(sheetId).people();
        Map<Long, List<CrewMember>> byCrew = members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(CrewMember::getCrewId));
        List<Listed> out = new ArrayList<>();
        for (Crew crew : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            Person lead = byId.get(crew.getLeadId());
            List<Long> counted = new ArrayList<>();
            counted.add(crew.getLeadId());
            List<Member> listed = new ArrayList<>();
            for (CrewMember m : byCrew.getOrDefault(crew.getId(), List.of())) {
                Person p = byId.get(m.getPersonId());
                if (p == null) {
                    continue;
                }
                listed.add(new Member(p.getId(), p.getName()));
                counted.add(p.getId());
            }
            BigDecimal due = counted.stream().map(figures::get).filter(Objects::nonNull)
                    .map(RollupService.Figures::dueTotal).filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
            out.add(new Listed(crew.getName(), crew.getLeadId(), lead == null ? null : lead.getName(), listed, due));
        }
        return out;
    }

    /** Add a crew (its name trimmed) led by one of the sheet's people; a blank name, one the sheet
     *  already has as a crew or a pool, or no lead is refused. A crew is also a pool (see PoolService). */
    @Transactional
    public Crew add(String sheetId, String user, String name, Long leadId) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw new InvalidCrewException("A crew's name cannot be blank");
        }
        if (leadId == null) {
            throw new InvalidCrewException("A crew needs a lead");
        }
        Person lead = people.findByIdAndSheetId(leadId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, leadId));
        if (crews.existsBySheetIdAndName(sheetId, n)) {
            throw new InvalidCrewException(n + " is already a crew");
        }
        if (pools.existsBySheetIdAndName(sheetId, n)) {
            throw new InvalidCrewException(n + " is already a pool");
        }
        Crew crew;
        try {
            crew = crews.saveAndFlush(new Crew(sheetId, n, lead.getId()));
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidCrewException(n + " is already a crew");
        }
        audit.change("CREW_ADDED", sheetId, user, "name=" + n, "lead=" + lead.getName());
        return crew;
    }

    /** Add a person to the named crew; its lead, or a person already in it, is refused. */
    @Transactional
    public CrewMember addMember(String sheetId, String user, String crewName, Long personId) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        String n = crewName == null ? "" : crewName.trim();
        Crew crew = crews.findBySheetIdAndName(sheetId, n)
                .orElseThrow(() -> new InvalidCrewException("No crew " + n));
        if (personId == null) {
            throw new InvalidCrewException("A member needs a person");
        }
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        if (person.getId().equals(crew.getLeadId())) {
            throw new InvalidCrewException(person.getName() + " leads " + n);
        }
        if (members.existsByCrewIdAndPersonId(crew.getId(), person.getId())) {
            throw new InvalidCrewException(person.getName() + " is already in " + n);
        }
        CrewMember member;
        try {
            member = members.saveAndFlush(new CrewMember(sheetId, crew.getId(), person.getId()));
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidCrewException(person.getName() + " is already in " + n);
        }
        audit.change("CREW_MEMBER_ADDED", sheetId, user, "crew=" + n, "name=" + person.getName());
        return member;
    }
}
