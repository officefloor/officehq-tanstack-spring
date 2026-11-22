package net.officefloor.hq.app.due;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compares a sheet with another: one line per grade, {@code <grade> <this sheet's> <the other's>},
 * each the grade's summary due-total (the due-totals of the people on that grade on the sheet's
 * today, retired people left out, n/a skipped). A grade the other sheet has no one on shows 0.00; an
 * other sheet that does not exist gives no lines.
 */
@Service
public class SheetCompareService {

    private final SheetService sheets;
    private final PersonService people;
    private final DueService dues;

    private final net.officefloor.hq.app.grade.GradeCatalog catalog;

    public SheetCompareService(SheetService sheets, PersonService people, DueService dues,
            net.officefloor.hq.app.grade.GradeCatalog catalog) {
        this.catalog = catalog;
        this.sheets = sheets;
        this.people = people;
        this.dues = dues;
    }

    @Transactional(readOnly = true)
    public List<String> compare(String sheet, String other) {
        if (!sheets.exists(other)) {
            return List.of();
        }
        Map<Grade, BigDecimal> mine = gradeTotals(sheet);
        Map<Grade, BigDecimal> theirs = gradeTotals(other);
        List<String> lines = new ArrayList<>();
        for (Grade g : catalog.ofAll(List.of(sheet, other))) {
            // a grade added on only one of the two sheets has no one on it on the other: 0.00
            lines.add(g.name() + " " + mine.getOrDefault(g, BigDecimal.ZERO).setScale(2).toPlainString() + " "
                    + theirs.getOrDefault(g, BigDecimal.ZERO).setScale(2).toPlainString());
        }
        return lines;
    }

    /** The summary's due-total per grade for a sheet. */
    private Map<Grade, BigDecimal> gradeTotals(String sheet) {
        Map<Grade, BigDecimal> grades = new java.util.LinkedHashMap<>();
        for (Grade g : catalog.ofAll(List.of(sheet))) {
            grades.put(g, BigDecimal.ZERO);
        }
        if (!sheets.exists(sheet)) {
            return grades;
        }
        DueService.Dues d = dues.dues(sheet);
        LocalDate today = sheets.today(sheet);
        for (Person p : people.list(sheet)) {
            if (p.getRetiredFrom() != null) {
                continue;
            }
            BigDecimal due = d.people().get(p.getId());
            if (due != null) {
                grades.merge(p.gradeOn(today), due, BigDecimal::add);
            }
        }
        return grades;
    }
}
