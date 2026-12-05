package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.settings.SettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compares a sheet with another, grade by grade: each grade's summary due-total (the due-totals of
 * the people on the grade on the sheet's today, retired people left out, n/a skipped) on this
 * sheet and on the other.
 */
@Service
public class CompareService {

    private final SheetRepository sheets;
    private final PersonRepository people;
    private final RollupService rollup;

    public CompareService(SheetRepository sheets, PersonRepository people, RollupService rollup) {
        this.sheets = sheets;
        this.people = people;
        this.rollup = rollup;
    }

    /** One line per grade of this sheet, "grade this other"; none when either sheet does not exist. */
    @Transactional(readOnly = true)
    public List<String> compare(String id, String other) {
        List<String> lines = new ArrayList<>();
        if (!sheets.existsById(id) || !sheets.existsById(other)) {
            return lines;
        }
        Map<String, Long> mine = gradeDue(id);
        Map<String, Long> theirs = gradeDue(other);
        for (String grade : sheets.findById(id).map(Sheet::getGrades).orElse(Sheet.BASE_GRADES)) {
            lines.add(grade + " " + format(mine.getOrDefault(grade, 0L)) + " " + format(theirs.getOrDefault(grade, 0L)));
        }
        return lines;
    }

    /** Each grade's summary due-total, in cents. */
    private Map<String, Long> gradeDue(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        RollupService.Snapshot snapshot = rollup.snapshot(sheetId);
        Map<String, Long> totals = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            if (p.isRetired() || today == null) {
                continue;
            }
            RollupService.Figures f = snapshot.people().get(p.getId());
            if (f == null || RollupService.NA.equals(f.dueTotal())) {
                continue;
            }
            long cents = new BigDecimal(f.dueTotal()).movePointRight(2).longValueExact();
            totals.merge(p.gradeOn(today), cents, Long::sum);
        }
        return totals;
    }

    private static String format(long cents) {
        return BigDecimal.valueOf(cents).movePointLeft(2).setScale(2).toPlainString();
    }
}
