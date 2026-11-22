package net.officefloor.hq.app.bulk;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;

/**
 * Retires a selection of people together from a date. Each person is retired exactly as the row's
 * retire would retire them, as its own change with its own audit lines and figures, in list order:
 * people by their place in the list. A person who cannot be retired is left as they are and not
 * counted. A viewer, or anyone on an archived sheet, retires no one: the count is 0 and nothing is
 * written.
 */
@Service
public class BulkRetireService {

    /** How many of the selected people were retired. */
    public record Result(int retired) {
    }

    private final PersonService people;
    private final RollupService rollup;
    private final AccessService access;
    private final SheetService sheets;

    public BulkRetireService(PersonService people, RollupService rollup, AccessService access, SheetService sheets) {
        this.people = people;
        this.rollup = rollup;
        this.access = access;
        this.sheets = sheets;
    }

    public Result retire(String sheet, String user, LocalDate from, Collection<Long> ids) {
        if (sheets.archived(sheet) || access.isViewer(sheet, user)) {
            return new Result(0); // a viewer retires no one; nothing changes on an archived sheet
        }
        Set<Long> selected = new HashSet<>(ids);
        List<Long> chosen = people.list(sheet).stream().map(Person::getId).filter(selected::contains).toList();
        int done = 0;
        for (Long id : chosen) {
            try {
                rollup.change(sheet, user, () -> people.retire(sheet, user, id, from));
                done++;
            } catch (RuntimeException refused) {
                // left as they are
            }
        }
        return new Result(done);
    }
}
