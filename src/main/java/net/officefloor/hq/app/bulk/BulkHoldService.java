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
 * Holds a selection of people together over a span of dates. Each person is held exactly as the
 * row's hold would hold them, as its own change with its own audit lines and figures, in list
 * order: people by their place in the list. A person who cannot be held is left as they are and
 * not counted. A viewer, or anyone on an archived sheet, holds no one: the count is 0 and nothing
 * is written.
 */
@Service
public class BulkHoldService {

    /** How many of the selected people were held. */
    public record Result(int held) {
    }

    private final PersonService people;
    private final RollupService rollup;
    private final AccessService access;
    private final SheetService sheets;

    public BulkHoldService(PersonService people, RollupService rollup, AccessService access, SheetService sheets) {
        this.people = people;
        this.rollup = rollup;
        this.access = access;
        this.sheets = sheets;
    }

    public Result hold(String sheet, String user, LocalDate from, LocalDate to, Collection<Long> ids) {
        if (sheets.archived(sheet) || access.isViewer(sheet, user)) {
            return new Result(0); // a viewer holds no one; nothing changes on an archived sheet
        }
        Set<Long> selected = new HashSet<>(ids);
        List<Long> chosen = people.list(sheet).stream().map(Person::getId).filter(selected::contains).toList();
        int done = 0;
        for (Long id : chosen) {
            try {
                rollup.change(sheet, user, () -> people.hold(sheet, user, id, from, to));
                done++;
            } catch (RuntimeException refused) {
                // left as they are
            }
        }
        return new Result(done);
    }
}
