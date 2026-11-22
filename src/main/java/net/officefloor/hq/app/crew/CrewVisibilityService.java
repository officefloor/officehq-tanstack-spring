package net.officefloor.hq.app.crew;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which people a user sees on the people list. A restricted user sees only the people of the crews
 * they lead or belong to (by a person with the user's name) and that person themselves; anyone else
 * sees everyone. Only the list's rows are narrowed: every other figure is still over everyone.
 */
@Service
public class CrewVisibilityService {

    /** Whether the user is restricted, and if so the ids of the people they see (in no set order). */
    public record VisibleView(boolean restricted, List<Long> personIds) {
    }

    private final AccessService access;
    private final CrewRepository crews;
    private final CrewMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;

    public CrewVisibilityService(AccessService access, CrewRepository crews, CrewMemberRepository members,
            PersonRepository people, SheetService sheets) {
        this.access = access;
        this.crews = crews;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
    }

    /** The people the user sees on the sheet's people list. */
    @Transactional(readOnly = true)
    public VisibleView visibleTo(String sheet, String user) {
        sheets.today(sheet); // refuses an unknown sheet
        String who = user == null ? "" : user.strip();
        if (access.roleOf(sheet, who) != Role.restricted) {
            return new VisibleView(false, List.of());
        }
        List<Long> selves = people.findBySheetIdOrderByPositionAscIdAsc(sheet).stream()
                .filter(p -> p.getName() != null && p.getName().strip().equals(who)).map(Person::getId).toList();
        Set<Long> seen = new LinkedHashSet<>(selves);
        List<Crew> all = crews.findBySheetIdOrderByIdAsc(sheet);
        List<CrewMember> ms = members.findByCrewIdInOrderByIdAsc(all.stream().map(Crew::getId).toList());
        for (Crew c : all) {
            List<Long> crewPeople = new ArrayList<>();
            if (c.getLeadId() != null) {
                crewPeople.add(c.getLeadId());
            }
            ms.stream().filter(m -> m.getCrewId().equals(c.getId())).forEach(m -> crewPeople.add(m.getPersonId()));
            if (crewPeople.stream().anyMatch(selves::contains)) {
                seen.addAll(crewPeople);
            }
        }
        return new VisibleView(true, List.copyOf(seen));
    }
}
