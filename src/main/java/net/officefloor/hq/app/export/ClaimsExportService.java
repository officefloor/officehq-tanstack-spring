package net.officefloor.hq.app.export;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The claims export: a header line {@code person,number,date,amount,due,status,period}, then one
 * line per claim, people in list order (retired people included) and each person's claims oldest
 * first, with the figures as the screen shows them: the number or nothing, the amount and due with
 * two decimals ("n/a" where unknown), and the name of the period holding the claim's due-by or
 * nothing. Quoting and line ends as the people export.
 */
@Service
public class ClaimsExportService {

    private final PersonService people;
    private final ClaimService claims;
    private final DueService dues;
    private final PeriodService periods;

    public ClaimsExportService(PersonService people, ClaimService claims, DueService dues, PeriodService periods) {
        this.people = people;
        this.claims = claims;
        this.dues = dues;
        this.periods = periods;
    }

    @Transactional(readOnly = true)
    public String csv(String sheet) {
        DueService.Dues d = dues.dues(sheet);
        List<Period> periodList = periods.list(sheet);
        Map<Long, List<Claim>> byPerson = new LinkedHashMap<>();
        List<Claim> newestFirst = claims.list(sheet);
        for (int i = newestFirst.size() - 1; i >= 0; i--) {
            Claim c = newestFirst.get(i);
            byPerson.computeIfAbsent(c.getPersonId(), k -> new ArrayList<>()).add(c);
        }
        StringBuilder out = new StringBuilder("person,number,date,amount,due,status,period\n");
        for (Person p : people.list(sheet)) {
            for (Claim c : byPerson.getOrDefault(p.getId(), List.of())) {
                String due = "";
                if (d.claims().containsKey(c.getId())) {
                    BigDecimal v = d.claims().get(c.getId());
                    due = v == null ? "n/a" : v.setScale(2).toPlainString();
                }
                out.append(PeopleExportService.field(p.getName())).append(',')
                        .append(PeopleExportService.field(c.getNumber() == null ? "" : c.getNumber())).append(',')
                        .append(PeopleExportService.field(c.getDate().toString())).append(',')
                        .append(PeopleExportService.field(c.getAmount().setScale(2).toPlainString())).append(',')
                        .append(PeopleExportService.field(due)).append(',')
                        .append(PeopleExportService.field(c.getStatus().name())).append(',')
                        .append(PeopleExportService.field(periodOf(periodList, c.getDueBy()))).append('\n');
            }
        }
        return out.toString();
    }

    private static String periodOf(List<Period> list, LocalDate date) {
        if (date == null) {
            return "";
        }
        for (Period p : list) {
            if (!date.isBefore(p.getFrom()) && !date.isAfter(p.getTo())) {
                return p.getName();
            }
        }
        return "";
    }
}
