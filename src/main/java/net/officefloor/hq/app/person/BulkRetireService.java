package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Retires a selection of people together, from a date (the sheet's today when none). Each selected
 * person on the sheet, in list order, is retired exactly as the row's retire would retire them, so
 * each writes its own PERSON_RETIRED and rollup lines. It is one change: when any retire is
 * refused, nothing is stored.
 */
@Service
public class BulkRetireService {

    /** How many people were retired. */
    public record Result(int retired) {}

    private final PersonService service;
    private final RoleService roles;

    public BulkRetireService(PersonService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @Transactional
    public Result retire(String sheetId, String user, Collection<Long> ids, LocalDate from) {
        if (roles.isReadOnlyFor(sheetId, user)) {
            // a viewer, or anyone on an archived sheet, changes nothing
            return new Result(0);
        }
        Set<Long> selected = Set.copyOf(ids);
        List<Person> ordered = service.list(sheetId).stream()
                .filter(p -> selected.contains(p.getId()))
                .toList();
        int retired = 0;
        for (Person p : ordered) {
            service.retire(sheetId, user, p.getId(), from);
            retired++;
        }
        return new Result(retired);
    }
}
