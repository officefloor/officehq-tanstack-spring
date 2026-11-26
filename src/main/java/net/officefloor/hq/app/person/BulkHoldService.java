package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Holds a selection of people together, from a from-date (the sheet's today when none) to a
 * to-date (open-ended when none). Each selected person on the sheet, in list order, is held exactly
 * as the row's hold would hold them, so each writes its own PERSON_HELD and rollup lines. It is one
 * change: when any hold is refused, nothing is stored.
 */
@Service
public class BulkHoldService {

    /** How many people were held. */
    public record Result(int held) {}

    private final PersonService service;
    private final RoleService roles;

    public BulkHoldService(PersonService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @Transactional
    public Result hold(String sheetId, String user, Collection<Long> ids, LocalDate from, LocalDate to) {
        if (roles.isReadOnlyFor(sheetId, user)) {
            // a viewer, or anyone on an archived sheet, changes nothing
            return new Result(0);
        }
        Set<Long> selected = Set.copyOf(ids);
        List<Person> ordered = service.list(sheetId).stream()
                .filter(p -> selected.contains(p.getId()))
                .toList();
        int held = 0;
        for (Person p : ordered) {
            service.hold(sheetId, user, p.getId(), from, to);
            held++;
        }
        return new Result(held);
    }
}
