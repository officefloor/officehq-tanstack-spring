package net.officefloor.hq.app.due;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.time.LocalDate;
import java.util.Deque;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consolidated figures over a sheet and all its descendants (a sheet's children are the sheets
 * naming it as their parent): the number of people (retired included, as the header counts them),
 * and each sheet's due-total and overdue-total as that sheet shows them, added up. A sheet with no
 * children has its own figures. Per grade, the due-totals of the people on that grade on their
 * sheet's today (retired people left out, as the summary does), added up over the tree; per status,
 * the number of claims in that status over the tree. While an as-of date is shown, every sheet of the tree is read as it
 * stood at the end of that date, with the date as its today (see the as-of filter).
 */
@Service
public class ConsolidatedService {

    public record Consolidated(int people, BigDecimal total, BigDecimal overdueTotal,
            Map<Grade, BigDecimal> grades, Map<ClaimStatus, Integer> statuses) {
    }

    private final SheetService sheets;
    private final PersonService people;
    private final DueService dues;
    private final ClaimService claims;

    public ConsolidatedService(SheetService sheets, PersonService people, DueService dues, ClaimService claims) {
        this.sheets = sheets;
        this.people = people;
        this.dues = dues;
        this.claims = claims;
    }

    @Transactional(readOnly = true)
    public Consolidated consolidated(String sheet) {
        int count = 0;
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal overdue = BigDecimal.ZERO;
        Map<Grade, BigDecimal> grades = new EnumMap<>(Grade.class);
        for (Grade g : Grade.values()) {
            grades.put(g, BigDecimal.ZERO);
        }
        Map<ClaimStatus, Integer> statuses = new EnumMap<>(ClaimStatus.class);
        for (ClaimStatus st : ClaimStatus.values()) {
            statuses.put(st, 0);
        }
        for (String s : family(sheet)) {
            var list = people.list(s);
            count += list.size();
            DueService.Dues d = dues.dues(s);
            total = total.add(d.total());
            overdue = overdue.add(d.totalOverdue().total());
            LocalDate today = sheets.today(s);
            for (Person p : list) {
                if (p.getRetiredFrom() != null) {
                    continue;
                }
                BigDecimal due = d.people().get(p.getId());
                if (due != null) {
                    grades.merge(p.gradeOn(today), due, BigDecimal::add);
                }
            }
            for (Claim c : claims.list(s)) {
                statuses.merge(c.getStatus(), 1, Integer::sum);
            }
        }
        return new Consolidated(count, total, overdue, grades, statuses);
    }

    /** The sheet and all its descendants, each once. */
    private Set<String> family(String sheet) {
        Set<String> seen = new LinkedHashSet<>();
        Deque<String> todo = new ArrayDeque<>();
        todo.add(sheet);
        while (!todo.isEmpty()) {
            String s = todo.poll();
            if (seen.add(s)) {
                todo.addAll(sheets.children(s));
            }
        }
        return seen;
    }
}
