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
 * Retires many people at once. Each selected person, in list order, is retired from the date exactly as
 * the row's retire would ({@link PersonService#retire}), each in its own transaction, with the same
 * PERSON_RETIRED and rollup lines; one that is refused changes nothing. A user who may change nothing on
 * the sheet (a viewer, or any user of an archived sheet) has each refused.
 */
@Service
public class BulkRetireService {

    /** How many people were retired and how many were refused. */
    public record Result(int retired, int refused) {
    }

    private final PersonService service;
    private final AccessService access;

    public BulkRetireService(PersonService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** {@code date} null: the sheet's today, as the row's retire takes a blank date. */
    public Result retire(String sheetId, Collection<Long> ids, LocalDate date, String user) {
        Set<Long> wanted = new HashSet<>(ids);
        List<Person> ordered = service.list(sheetId).stream().filter(p -> wanted.contains(p.getId())).toList();
        int retired = 0;
        int refused = wanted.size() - ordered.size();
        for (Person p : ordered) {
            try {
                access.requireEditor(sheetId, user);
                service.retire(sheetId, p.getId(), date, user);
                retired++;
            } catch (ResponseStatusException | org.springframework.dao.OptimisticLockingFailureException e) {
                refused++;
            }
        }
        return new Result(retired, refused);
    }
}
