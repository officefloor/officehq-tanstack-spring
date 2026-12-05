package net.officefloor.hq.app.crew;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingsService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which rows of the people list a user sees. Everyone sees every person, but a restricted user: they
 * see only the person with their name (by name or alias) and the leads and members of the crews that
 * person leads or belongs to. Every other figure on the screen is still over everyone on the sheet.
 */
@Service
public class PeopleShownService {

    /** The people a user sees on the people list: all of them when {@code restricted} is false, else
     *  only those whose ids are in {@code ids}. */
    public record PeopleShown(boolean restricted, List<Long> ids) {
    }

    private final SettingsService settings;
    private final SheetService sheets;
    private final PersonRepository people;
    private final CrewRepository crews;
    private final CrewMemberRepository members;

    public PeopleShownService(SettingsService settings, SheetService sheets, PersonRepository people,
            CrewRepository crews, CrewMemberRepository members) {
        this.settings = settings;
        this.sheets = sheets;
        this.people = people;
        this.crews = crews;
        this.members = members;
    }

    @Transactional
    public PeopleShown shown(String sheetId, String user) {
        sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.RESTRICTED) {
            return new PeopleShown(false, List.of());
        }
        Person me = people.findOneGoingBy(sheetId, Person.keyOf(user)).orElse(null);
        if (me == null) {
            return new PeopleShown(true, List.of());
        }
        Set<Long> crewIds = new LinkedHashSet<>();
        for (Crew c : crews.findBySheetIdAndLeadIdOrderByIdAsc(sheetId, me.getId())) {
            crewIds.add(c.getId());
        }
        for (CrewMember m : members.findByPersonIdOrderByIdAsc(me.getId())) {
            crewIds.add(m.getCrewId());
        }
        Set<Long> ids = new LinkedHashSet<>();
        ids.add(me.getId());
        for (Crew c : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            if (crewIds.contains(c.getId()) && c.getLeadId() != null) {
                ids.add(c.getLeadId());
            }
        }
        for (CrewMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            if (crewIds.contains(m.getCrewId())) {
                ids.add(m.getPersonId());
            }
        }
        return new PeopleShown(true, List.copyOf(ids));
    }
}
