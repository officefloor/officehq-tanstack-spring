package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds people across a sheet's tree: the sheet itself, then every other sheet of its tree (its
 * ancestors and descendants) by sheet id; on each sheet, in list order, everyone whose name or an
 * alias contains the text, case ignored. Each is given with their due-total as their sheet shows it.
 */
@Service
public class TreeSearchService {

    /** One person found: their sheet, name, due-total (n/a: none) and grade in force on their sheet's today. */
    public record Found(String sheetId, String name, String dueTotal, String grade) {}

    private final PersonService personService;
    private final PersonRepository people;
    private final RollupService rollup;
    private final SheetService sheets;

    public TreeSearchService(PersonService personService, PersonRepository people, RollupService rollup,
                             SheetService sheets) {
        this.personService = personService;
        this.people = people;
        this.rollup = rollup;
        this.sheets = sheets;
    }

    @Transactional(readOnly = true)
    public List<Found> search(String sheetId, String text) {
        String needle = text == null ? "" : text.toLowerCase(Locale.ROOT);
        List<String> sheetIds = new ArrayList<>();
        sheetIds.add(sheetId);
        personService.treeSheetIds(sheetId).stream().sorted().forEach(sheetIds::add);
        List<Found> found = new ArrayList<>();
        for (String id : sheetIds) {
            List<Person> onSheet = people.findBySheetIdOrderByPositionAscIdAsc(id);
            if (onSheet.isEmpty()) continue;
            Map<Long, RollupService.Figures> figures = rollup.figures(id);
            LocalDate today = sheets.today(id);
            for (Person p : onSheet) {
                if (matches(p, needle)) {
                    RollupService.Figures f = figures.get(p.getId());
                    found.add(new Found(id, p.getName(), f == null ? "n/a" : f.dueTotal(), p.gradeOn(today)));
                }
            }
        }
        return found;
    }

    private static boolean matches(Person p, String needle) {
        if (p.getName().toLowerCase(Locale.ROOT).contains(needle)) return true;
        return p.getAliases().stream().anyMatch(a -> a.toLowerCase(Locale.ROOT).contains(needle));
    }
}
