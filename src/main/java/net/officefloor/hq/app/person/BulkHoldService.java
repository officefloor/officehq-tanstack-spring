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

/** Holds several people at once. Each selected person, in list order, gets a hold from the from-date
 *  to the to-date exactly as the row's hold would, each in its own change with its own PERSON_HELD
 *  and rollup lines; one that is refused is left as it is and the rest go on. */
@Service
public class BulkHoldService {

    private final PersonService people;
    private final RoleService roles;

    public BulkHoldService(PersonService people, RoleService roles) {
        this.people = people;
        this.roles = roles;
    }

    /** Not one transaction: each person is held in its own (see PersonService.hold). Returns how
     *  many people were held. */
    public int hold(String sheetId, String user, Collection<Long> ids, LocalDate from, LocalDate to) {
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
        int held = 0;
        for (Person p : selected) {
            try {
                people.hold(sheetId, user, p.getId(), from, to);
                held++;
            } catch (ResponseStatusException refused) {
                // Left as it is.
            }
        }
        return held;
    }
}
