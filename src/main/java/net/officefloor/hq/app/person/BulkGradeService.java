package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gives a selection of people a grade together, from a date (the sheet's today when none). Each
 * selected person on the sheet, in list order, is saved exactly as the person form would save them
 * with that grade and from-date — name and terms kept — so each writes its own PERSON_EDITED and
 * rollup lines. It is one change: when any save is refused, nothing is stored.
 */
@Service
public class BulkGradeService {

    /** How many people were given the grade. */
    public record Result(int changed) {}

    private final PersonService service;
    private final RoleService roles;

    public BulkGradeService(PersonService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @Transactional
    public Result grade(String sheetId, String user, Collection<Long> ids, String grade, LocalDate from) {
        if (roles.isReadOnlyFor(sheetId, user)) {
            // a viewer, or anyone on an archived sheet, changes nothing
            return new Result(0);
        }
        Set<Long> selected = Set.copyOf(ids);
        List<Person> ordered = service.list(sheetId).stream()
                .filter(p -> selected.contains(p.getId()))
                .toList();
        int changed = 0;
        for (Person p : ordered) {
            service.edit(sheetId, user, p.getId(), null, p.getName(), grade, from, p.getTerms(), p.getContact());
            changed++;
        }
        return new Result(changed);
    }
}
