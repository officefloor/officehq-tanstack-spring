package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A sheet's per-grade due-totals as its summary shows them: per grade in force on the sheet's
 * today, the due-totals of the people on it (retired people left out, n/a ones adding nothing)
 * added up.
 */
@Service
public class GradeDueTotals {

    private final SheetService sheets;
    private final PersonRepository people;
    private final Rollup rollup;

    public GradeDueTotals(SheetService sheets, PersonRepository people, Rollup rollup) {
        this.sheets = sheets;
        this.people = people;
        this.rollup = rollup;
    }

    /** Per grade with anyone on it, its due-total with two decimals; null for a sheet never loaded (it is not made). */
    @Transactional(readOnly = true)
    public Map<String, String> of(String sheetId) {
        if (!sheets.exists(sheetId)) {
            return null;
        }
        LocalDate today = sheets.today(sheetId);
        Rollup.Snapshot now = rollup.snapshot(sheetId);
        Map<String, BigDecimal> sums = new LinkedHashMap<>();
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (person.isRetired()) {
                continue;
            }
            Rollup.Figures figures = now.people().get(person.getId());
            BigDecimal due = figures == null || "n/a".equals(figures.dueTotal()) ? BigDecimal.ZERO
                    : new BigDecimal(figures.dueTotal());
            sums.merge(person.gradeOn(today), due, BigDecimal::add);
        }
        Map<String, String> result = new LinkedHashMap<>();
        sums.forEach((grade, sum) -> result.put(grade, sum.setScale(2).toPlainString()));
        return result;
    }
}
