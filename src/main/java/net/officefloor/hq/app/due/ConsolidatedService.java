package net.officefloor.hq.app.due;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consolidated figures over a sheet and all its descendants (a sheet's children are the sheets
 * naming it as their parent): the number of people (retired included, as the header counts them),
 * and each sheet's due-total and overdue-total as that sheet shows them, added up. A sheet with no
 * children has its own figures. While an as-of date is shown, every sheet of the tree is read as it
 * stood at the end of that date, with the date as its today (see the as-of filter).
 */
@Service
public class ConsolidatedService {

    public record Consolidated(int people, BigDecimal total, BigDecimal overdueTotal) {
    }

    private final SheetService sheets;
    private final PersonService people;
    private final DueService dues;

    public ConsolidatedService(SheetService sheets, PersonService people, DueService dues) {
        this.sheets = sheets;
        this.people = people;
        this.dues = dues;
    }

    @Transactional(readOnly = true)
    public Consolidated consolidated(String sheet) {
        int count = 0;
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal overdue = BigDecimal.ZERO;
        for (String s : family(sheet)) {
            count += people.list(s).size();
            DueService.Dues d = dues.dues(s);
            total = total.add(d.total());
            overdue = overdue.add(d.totalOverdue().total());
        }
        return new Consolidated(count, total, overdue);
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
