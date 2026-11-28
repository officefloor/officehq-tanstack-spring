package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;
import java.util.LinkedHashSet;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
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
    private final RoleService roles;
    private final SheetService sheets;

    public PersonBulkService(PersonService service, PersonRepository people, RoleService roles, SheetService sheets) {
        this.service = service;
        this.people = people;
        this.roles = roles;
        this.sheets = sheets;
    }

    /**
     * Give each selected person a grade from a from-date (null: the sheet's today), in list order (the
     * order people were added), exactly as saving the person form with that grade and from-date would:
     * the name and terms are kept. Returns how many were changed; a selected id that is not a person
     * of this sheet, or a person whose save is refused, is left as it is.
     */
    public int grade(String sheetId, Collection<Long> ids, String grade, LocalDate from, String by) {
        if (roles.isViewer(sheetId, by) || sheets.isArchived(sheetId)) {
            // a viewer's (or an archived sheet's) bulk action goes through with nothing done
            return 0;
        }
        Set<Long> selected = new LinkedHashSet<>(ids);
        int changed = 0;
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (!selected.contains(p.getId())) {
                continue;
            }
            try {
                service.edit(sheetId, p.getId(), p.getVersion(), p.getName(), grade, from, p.getTerms(), p.getContact(), by);
                changed++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return changed;
    }

    /**
     * Retire each selected person from a date (null: the sheet's today), in list order, exactly as the
     * row's own retire would (each with its PERSON_RETIRED and rollup lines). Returns how many were
     * retired; a selected id that is not a person of this sheet, or a refused retire, is left as it is.
     */
    public int retire(String sheetId, Collection<Long> ids, LocalDate from, String by) {
        if (roles.isViewer(sheetId, by) || sheets.isArchived(sheetId)) {
            return 0;
        }
        Set<Long> selected = new LinkedHashSet<>(ids);
        int retired = 0;
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (!selected.contains(p.getId())) {
                continue;
            }
            try {
                service.retire(sheetId, p.getId(), from, by);
                retired++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return retired;
    }

    /**
     * Hold each selected person from a from-date (null: the sheet's today) to an optional to-date, in
     * list order, exactly as the row's own hold would (each with its PERSON_HELD and rollup lines).
     * Returns how many were held; a selected id that is not a person of this sheet, or a refused hold,
     * is left as it is.
     */
    public int hold(String sheetId, Collection<Long> ids, LocalDate from, LocalDate to, String by) {
        if (roles.isViewer(sheetId, by) || sheets.isArchived(sheetId)) {
            return 0;
        }
        Set<Long> selected = new LinkedHashSet<>(ids);
        int held = 0;
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (!selected.contains(p.getId())) {
                continue;
            }
            try {
                service.hold(sheetId, p.getId(), from, to, by);
                held++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return held;
    }
}
