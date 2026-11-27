package net.officefloor.hq.app.search;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetParentRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Searches a sheet's whole tree (its topmost ancestor and every descendant of it) for people whose
 * name or an alias contains the text, ignoring case. Served outside {@code /api/sheets/<id>}, so it
 * reads the store as it is now. Also exports everyone in the tree.
 */
@RestController
@RequestMapping("/api/tree-search")
public class TreeSearchController {

    /** One match: the sheet it is on, the person's name with the grade in force on that sheet's today, and their due-total (two decimals or n/a). */
    public record Match(String sheet, String name, String dueTotal) {
    }

    private final RollupService rollup;
    private final SheetParentRepository parents;
    private final PersonRepository people;
    private final PersonService personService;

    public TreeSearchController(RollupService rollup, SheetParentRepository parents, PersonRepository people,
            PersonService personService) {
        this.rollup = rollup;
        this.parents = parents;
        this.people = people;
        this.personService = personService;
    }

    /** This sheet's matches first, in list order; then the tree's other sheets' by sheet id. */
    @GetMapping("/{sheetId}")
    @Transactional(readOnly = true)
    public List<Match> search(@PathVariable String sheetId, @RequestParam(defaultValue = "") String q) {
        String text = q.toLowerCase(Locale.ROOT);
        List<Match> out = new ArrayList<>();
        for (String id : treeOrder(sheetId)) {
            RollupService.Snapshot snap = rollup.snapshot(id);
            for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(id)) {
                if (!matches(p, text)) {
                    continue;
                }
                RollupService.Figures f = snap.people().get(p.getId());
                out.add(new Match(id, p.getName() + " (" + personService.gradeToday(id, p) + ")", f == null ? "n/a" : f.dueTotal()));
            }
        }
        return out;
    }

    /** One exported person: the sheet, the name, the grade in force on that sheet's today, and the due-total (two decimals or n/a). */
    public record ExportRow(String sheet, String name, String grade, String dueTotal) {
    }

    /** Everyone in the tree (retired too): this sheet's people first in list order, then the tree's other sheets' by sheet id. */
    @GetMapping("/{sheetId}/export")
    @Transactional(readOnly = true)
    public List<ExportRow> export(@PathVariable String sheetId) {
        List<ExportRow> out = new ArrayList<>();
        for (String id : treeOrder(sheetId)) {
            RollupService.Snapshot snap = rollup.snapshot(id);
            for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(id)) {
                RollupService.Figures f = snap.people().get(p.getId());
                out.add(new ExportRow(id, p.getName(), personService.gradeToday(id, p), f == null ? "n/a" : f.dueTotal()));
            }
        }
        return out;
    }

    /** This sheet, then every other sheet of its tree (its topmost ancestor and all under it) by sheet id. */
    private List<String> treeOrder(String sheetId) {
        String root = sheetId;
        Set<String> seen = new HashSet<>(List.of(sheetId));
        for (String at = parents.parentOf(sheetId); at != null && seen.add(at); at = parents.parentOf(at)) {
            root = at;
        }
        Set<String> tree = new HashSet<>(parents.descendants(root));
        tree.add(root);
        tree.remove(sheetId);
        List<String> ids = new ArrayList<>();
        ids.add(sheetId);
        ids.addAll(tree.stream().sorted().toList());
        return ids;
    }

    private static boolean matches(Person p, String text) {
        if (text.isEmpty() || p.getName().toLowerCase(Locale.ROOT).contains(text)) {
            return true;
        }
        return p.getAliases().stream().anyMatch(a -> a.toLowerCase(Locale.ROOT).contains(text));
    }
}
