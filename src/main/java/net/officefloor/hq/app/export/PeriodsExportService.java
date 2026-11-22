package net.officefloor.hq.app.export;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The period export: a header line {@code person,period,figure,carried}, then one line per person
 * and period, people in list order (retired people included) and periods in the order added, with
 * each person's due-total and carried figure for the period as the rows show them (0.00 where there
 * is none, "n/a" where unknown). Quoting and line ends as the people export.
 */
@Service
public class PeriodsExportService {

    private final PersonService people;
    private final DueService dues;
    private final PeriodService periods;

    public PeriodsExportService(PersonService people, DueService dues, PeriodService periods) {
        this.people = people;
        this.dues = dues;
        this.periods = periods;
    }

    @Transactional(readOnly = true)
    public String csv(String sheet) {
        DueService.Dues d = dues.dues(sheet);
        List<Period> added = new ArrayList<>(periods.list(sheet));
        added.sort(Comparator.comparing(Period::getId));
        StringBuilder out = new StringBuilder("person,period,figure,carried\n");
        for (Person p : people.list(sheet)) {
            for (Period period : added) {
                out.append(PeopleExportService.field(p.getName())).append(',')
                        .append(PeopleExportService.field(period.getName())).append(',')
                        .append(PeopleExportService.field(shown(d.peoplePeriods().get(p.getId()), period.getName())))
                        .append(',')
                        .append(PeopleExportService.field(shown(d.peopleCarried().get(p.getId()), period.getName())))
                        .append('\n');
            }
        }
        return out.toString();
    }

    private static String shown(Map<String, BigDecimal> byPeriod, String period) {
        if (byPeriod == null || !byPeriod.containsKey(period)) {
            return "0.00";
        }
        BigDecimal v = byPeriod.get(period);
        return v == null ? "n/a" : v.setScale(2).toPlainString();
    }
}
