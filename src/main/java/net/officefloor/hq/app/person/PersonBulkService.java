package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;
import java.util.LinkedHashSet;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Actions on many selected people at once. Each person is changed in its own transaction (through
 * {@link PersonService}), exactly as their own form would change them, in list order.
 */
@Service
public class PersonBulkService {

    private final PersonService service;
    private final PersonRepository people;

    public PersonBulkService(PersonService service, PersonRepository people) {
        this.service = service;
        this.people = people;
    }

    /**
     * Give each selected person a grade from a from-date (null: the sheet's today), in list order (the
     * order people were added), exactly as saving the person form with that grade and from-date would:
     * the name and terms are kept. Returns how many were changed; a selected id that is not a person
     * of this sheet, or a person whose save is refused, is left as it is.
     */
    public int grade(String sheetId, Collection<Long> ids, String grade, LocalDate from, String by) {
        Set<Long> selected = new LinkedHashSet<>(ids);
        int changed = 0;
        for (Person p : people.findBySheetIdOrderByIdAsc(sheetId)) {
            if (!selected.contains(p.getId())) {
                continue;
            }
            try {
                service.edit(sheetId, p.getId(), p.getVersion(), p.getName(), grade, from, p.getTerms(), by);
                changed++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return changed;
    }
}
