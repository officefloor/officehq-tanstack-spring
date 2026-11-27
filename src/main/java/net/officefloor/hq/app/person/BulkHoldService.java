package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Holds many people at once. Each selected person, in list order, is held from the from-date to the
 * optional to-date exactly as the row's hold would ({@link PersonService#hold}), each in its own
 * transaction, with the same PERSON_HELD and rollup lines; one that is refused changes nothing. A user who
 * may change nothing on the sheet (a viewer, or any user of an archived sheet) has each refused.
 */
@Service
public class BulkHoldService {

    /** How many people were held and how many were refused. */
    public record Result(int held, int refused) {
    }

    private final PersonService service;
    private final AccessService access;

    public BulkHoldService(PersonService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** {@code from} null: the sheet's today, as the row's hold takes a blank from-date. */
    public Result hold(String sheetId, Collection<Long> ids, LocalDate from, LocalDate to, String user) {
        Set<Long> wanted = new HashSet<>(ids);
        List<Person> ordered = service.list(sheetId).stream().filter(p -> wanted.contains(p.getId())).toList();
        int held = 0;
        int refused = wanted.size() - ordered.size();
        for (Person p : ordered) {
            try {
                access.requireEditor(sheetId, user);
                service.hold(sheetId, p.getId(), from, to, user);
                held++;
            } catch (ResponseStatusException | org.springframework.dao.OptimisticLockingFailureException e) {
                refused++;
            }
        }
        return new Result(held, refused);
    }
}
