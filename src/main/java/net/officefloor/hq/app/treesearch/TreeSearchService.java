package net.officefloor.hq.app.treesearch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonAlias;
import net.officefloor.hq.app.people.PersonAliasRepository;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.SheetParents;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Searches the sheet's tree (the sheet, its ancestors and its descendants) for the people whose
 * name or one of whose aliases contains the text, case ignored (blank: everyone). One line per
 * person, "&lt;sheet id&gt; &lt;name&gt; (&lt;grade in force on that sheet's today&gt;) &lt;due-total&gt;": the sheet's own people first in list
 * order, then the other sheets' (sheets by id, each in list order).
 */
@Service
public class TreeSearchService {

    private final SheetParents parents;
    private final PersonRepository people;
    private final PersonAliasRepository aliases;
    private final Rollup rollup;
    private final SheetService sheetService;

    public TreeSearchService(SheetParents parents, PersonRepository people, PersonAliasRepository aliases,
            Rollup rollup, SheetService sheetService) {
        this.sheetService = sheetService;
        this.parents = parents;
        this.people = people;
        this.aliases = aliases;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public List<String> search(String sheetId, String text) {
        String needle = text == null ? "" : text.toLowerCase(Locale.ROOT);
        List<String> others = new ArrayList<>(parents.treeOf(sheetId));
        others.sort(null);
        List<String> sheets = new ArrayList<>();
        sheets.add(sheetId);
        sheets.addAll(others);
        List<String> out = new ArrayList<>();
        for (String sheet : sheets) {
            Map<Long, List<String>> aliasesOf = new HashMap<>();
            for (PersonAlias a : aliases.findBySheetId(sheet)) {
                aliasesOf.computeIfAbsent(a.getPersonId(), id -> new ArrayList<>()).add(a.getAlias());
            }
            Map<Long, Rollup.Figures> figures = rollup.snapshot(sheet).people();
            java.time.LocalDate today = sheetService.today(sheet);
            Set<Long> listed = new HashSet<>();
            for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheet)) {
                if (!listed.add(person.getId())) {
                    continue;
                }
                boolean match = contains(person.getName(), needle)
                        || aliasesOf.getOrDefault(person.getId(), List.of()).stream().anyMatch(a -> contains(a, needle));
                if (match) {
                    Rollup.Figures f = figures.get(person.getId());
                    out.add(sheet + " " + person.getName() + " (" + person.gradeOn(today) + ") " + (f == null ? "n/a" : f.dueTotal()));
                }
            }
        }
        return out;
    }

    /** One person of the tree as the tree export shows them. */
    public record TreePerson(String sheet, String name, String grade, String dueTotal) {
    }

    /**
     * The people of the sheet's whole tree (its topmost ancestor and every sheet below it): this
     * sheet's people first in list order, then the other sheets' (sheets by id, each in list
     * order), each with the grade in force on that sheet's today and their due-total (n/a when none).
     */
    @Transactional(readOnly = true)
    public List<TreePerson> tree(String sheetId) {
        String root = sheetId;
        Set<String> up = new HashSet<>(List.of(sheetId));
        for (String next = parents.parentOf(root); next != null && up.add(next); next = parents.parentOf(next)) {
            root = next;
        }
        Set<String> all = new HashSet<>(parents.descendants(root));
        all.add(root);
        all.remove(sheetId);
        List<String> others = new ArrayList<>(all);
        others.sort(null);
        List<String> sheets = new ArrayList<>();
        sheets.add(sheetId);
        sheets.addAll(others);
        List<TreePerson> out = new ArrayList<>();
        for (String sheet : sheets) {
            Map<Long, Rollup.Figures> figures = rollup.snapshot(sheet).people();
            java.time.LocalDate today = sheetService.today(sheet);
            Set<Long> listed = new HashSet<>();
            for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheet)) {
                if (listed.add(person.getId())) {
                    Rollup.Figures f = figures.get(person.getId());
                    out.add(new TreePerson(sheet, person.getName(), String.valueOf(person.gradeOn(today)),
                            f == null ? "n/a" : f.dueTotal()));
                }
            }
        }
        return out;
    }

    private static boolean contains(String value, String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }
}
