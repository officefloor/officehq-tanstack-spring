package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tree search: over a sheet and every other sheet of its tree (the topmost sheet above it and
 * every sheet below that), each person whose name or an alias contains the text, case ignored —
 * this sheet's people first, in list order, then the other sheets' people by sheet id, each sheet's
 * in its list order — with their due-total as their sheet shows it.
 */
@Service
public class TreeSearchService {

    /** A person found: their sheet, their name, their grade in force on their sheet's today (null:
     *  none) and their due-total (null: n/a). */
    public record Found(String sheetId, String name, String grade, BigDecimal dueTotal) {
    }

    private final RollupService rollup;
    private final SheetRepository sheets;
    private final PersonRepository people;

    public TreeSearchService(RollupService rollup, SheetRepository sheets, PersonRepository people) {
        this.rollup = rollup;
        this.sheets = sheets;
        this.people = people;
    }

    @Transactional(readOnly = true)
    public List<Found> search(String sheetId, String text) {
        String needle = text == null ? "" : text.toLowerCase(Locale.ROOT);
        List<String> order = new ArrayList<>();
        order.add(sheetId);
        Set<String> others = new TreeSet<>(treeOf(sheetId));
        others.remove(sheetId);
        order.addAll(others);
        List<Found> found = new ArrayList<>();
        for (String id : order) {
            Map<Long, RollupService.Figures> figures = rollup.capture(id).people();
            LocalDate today = sheets.findById(id).map(Sheet::getToday).orElse(null);
            for (Person person : people.findBySheetIdOrderByListPositionAscIdAsc(id)) {
                if (matches(person, needle)) {
                    RollupService.Figures f = figures.get(person.getId());
                    found.add(new Found(id, person.getName(),
                            today == null ? null : person.gradeOn(today), f == null ? null : f.dueTotal()));
                }
            }
        }
        return found;
    }

    private static boolean matches(Person person, String needle) {
        if (person.getName().toLowerCase(Locale.ROOT).contains(needle)) {
            return true;
        }
        return person.getAliases().stream().anyMatch(a -> a.toLowerCase(Locale.ROOT).contains(needle));
    }

    /** Every sheet of the sheet's tree: its topmost ancestor and all below it (loops not followed round). */
    private Set<String> treeOf(String sheetId) {
        String root = sheetId;
        Set<String> up = new HashSet<>();
        up.add(root);
        while (true) {
            String parent = sheets.findById(root).map(Sheet::getParentId).orElse(null);
            if (parent == null || !up.add(parent) || sheets.findById(parent).isEmpty()) {
                break;
            }
            root = parent;
        }
        Set<String> seen = new HashSet<>();
        Deque<String> todo = new ArrayDeque<>();
        todo.add(root);
        while (!todo.isEmpty()) {
            String id = todo.poll();
            if (!seen.add(id)) {
                continue;
            }
            for (Sheet child : sheets.findByParentIdOrderByIdAsc(id)) {
                todo.add(child.getId());
            }
        }
        seen.add(sheetId);
        return seen;
    }
}
