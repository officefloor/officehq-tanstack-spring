package net.officefloor.hq.app.search;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Searches the people of a sheet and of every other sheet of its tree by name or alias. Reads only:
 * nothing is created and nothing is audited.
 */
@Service
public class TreeSearchService {

    /**
     * A person found: the sheet they are on, their name, their due-total as the sheet shows it and
     * their grade in force on that sheet's today.
     */
    public record Found(String sheetId, String name, String dueTotal, String grade) {
    }

    private final SheetService sheets;
    private final PersonRepository people;
    private final RollupService rollup;
    private final SheetRepository sheetStore;

    public TreeSearchService(SheetService sheets, PersonRepository people, RollupService rollup,
            SheetRepository sheetStore) {
        this.sheets = sheets;
        this.sheetStore = sheetStore;
        this.people = people;
        this.rollup = rollup;
    }

    /**
     * Every person whose name or an alias contains {@code text} (case ignored; blank matches
     * everyone): the sheet's own people first in list order, then the other sheets' of its tree by
     * sheet id, each in list order.
     */
    @Transactional(readOnly = true)
    public List<Found> search(String sheetId, String text) {
        String needle = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        List<String> order = new ArrayList<>();
        order.add(sheetId);
        order.addAll(new TreeSet<>(sheets.treeOthers(sheetId)));
        List<Found> found = new ArrayList<>();
        for (String id : order) {
            List<Person> matching = people.findBySheetIdOrderByListPositionAscIdAsc(id).stream()
                    .filter(p -> matches(p, needle)).toList();
            if (matching.isEmpty()) {
                continue;
            }
            RollupService.Snapshot figures = rollup.snapshot(id);
            LocalDate today = sheetStore.findById(id).map(Sheet::getToday).orElse(null);
            for (Person p : matching) {
                RollupService.Figures f = figures.people().get(p.getId());
                found.add(new Found(id, p.getName(), f == null ? RollupService.NA : f.dueTotal(),
                        p.gradeOn(today)));
            }
        }
        return found;
    }

    /** Every person of the sheet's tree, in the order {@link #search} lists them. */
    @Transactional(readOnly = true)
    public List<Found> treePeople(String sheetId) {
        return search(sheetId, "");
    }

    private static boolean matches(Person p, String needle) {
        if (needle.isEmpty() || p.getName().toLowerCase(Locale.ROOT).contains(needle)) {
            return true;
        }
        return p.getAliases().stream().anyMatch(a -> a.toLowerCase(Locale.ROOT).contains(needle));
    }
}
