package net.officefloor.hq.app.export;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The people export: a header line {@code name,grade,retired-from,due-total}, then one line per
 * person in list order (retired people included) with the grade in force on the sheet's today, the
 * retired-from date or nothing, and the due-total as shown ("n/a" where unknown). A value holding a
 * comma, a quote or a line break is wrapped in double quotes with inner quotes doubled; every line
 * ends with a line feed.
 */
@Service
public class PeopleExportService {

    private final PersonService people;
    private final DueService dues;
    private final SheetService sheets;

    public PeopleExportService(PersonService people, DueService dues, SheetService sheets) {
        this.people = people;
        this.dues = dues;
        this.sheets = sheets;
    }

    @Transactional(readOnly = true)
    public String csv(String sheet) {
        LocalDate today = sheets.today(sheet);
        DueService.Dues d = dues.dues(sheet);
        List<Person> list = people.list(sheet);
        StringBuilder out = new StringBuilder("name,grade,retired-from,due-total\n");
        for (Person p : list) {
            BigDecimal due = d.people().get(p.getId());
            out.append(field(p.getName())).append(',')
                    .append(field(p.gradeOn(today).name())).append(',')
                    .append(p.getRetiredFrom() == null ? "" : field(p.getRetiredFrom().toString())).append(',')
                    .append(field(due == null ? "n/a" : due.setScale(2).toPlainString())).append('\n');
        }
        return out.toString();
    }

    static String field(String value) {
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }
}
