package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Retires several people at once. Each selected person, in list order, is retired from the date
 *  exactly as the row's retire would, each in its own change with its own PERSON_RETIRED and rollup
 *  lines; one that is refused is left as it is and the rest go on. */
@Service
public class BulkRetireService {

    private final PersonService people;
    private final RoleService roles;

    public BulkRetireService(PersonService people, RoleService roles) {
        this.people = people;
        this.roles = roles;
    }

    /** Not one transaction: each person is retired in its own (see PersonService.retire). Returns
     *  how many people were retired. */
    public int retire(String sheetId, String user, Collection<Long> ids, LocalDate date) {
        if (roles.isArchived(sheetId)) {
            // An archived sheet refuses every change.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet is archived");
        }
        if (roles.isViewer(sheetId, user)) {
            // A viewer changes nothing: every selected person is refused.
            return 0;
        }
        Set<Long> wanted = new HashSet<>(ids);
        List<Person> selected = people.list(sheetId, user).stream()
                .filter(p -> wanted.contains(p.getId()))
                .toList();
        int retired = 0;
        for (Person p : selected) {
            try {
                people.retire(sheetId, user, p.getId(), date);
                retired++;
            } catch (ResponseStatusException refused) {
                // Left as it is.
            }
        }
        return retired;
    }
}
