package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;
import net.officefloor.hq.app.history.SheetAsOf;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A sheet's consolidated figures: over the sheet and all its descendants (its children are the
 * sheets naming it as their parent, and so on down), the number of people, and each sheet's
 * due-total and overdue-total — as that sheet shows them — added up. A sheet with no children has
 * its own figures.
 */
@Service
public class ConsolidatedService {

    public record Consolidated(int people, BigDecimal dueTotal, BigDecimal overdueTotal) {
    }

    private final RollupService rollup;
    private final SheetRepository sheets;
    private final SheetAsOf sheetAsOf;

    public ConsolidatedService(RollupService rollup, SheetRepository sheets, SheetAsOf sheetAsOf) {
        this.rollup = rollup;
        this.sheets = sheets;
        this.sheetAsOf = sheetAsOf;
    }

    /**
     * The sheet's consolidated figures as of a date: every sheet of the tree as it stood at the end of that
     * day (see {@link SheetAsOf}), with that date as its today. The tree is walked down from the sheet: a
     * sheet below it counts when, as it stood then, it named the sheet above as its parent.
     */
    public Consolidated of(String sheetId, LocalDate date) {
        synchronized (SheetAsOf.lockFor(sheetId)) {
            return sheetAsOf.atEndOfMany(rebuild -> {
                int people = 0;
                BigDecimal due = BigDecimal.ZERO.setScale(2);
                BigDecimal overdue = BigDecimal.ZERO.setScale(2);
                Set<String> seen = new LinkedHashSet<>();
                Deque<String[]> todo = new ArrayDeque<>();
                todo.add(new String[] { sheetId, null });
                while (!todo.isEmpty()) {
                    String[] next = todo.poll();
                    String id = next[0];
                    if (seen.contains(id) || sheets.findById(id).isEmpty()) {
                        continue;
                    }
                    rebuild.sheet(id, date);
                    Sheet then = sheets.findById(id).orElseThrow();
                    if (next[1] != null && !next[1].equals(then.getParentId())) {
                        continue; // not below that sheet then
                    }
                    seen.add(id);
                    RollupService.Snapshot snapshot = rollup.capture(id);
                    people += snapshot.people().size();
                    due = due.add(snapshot.dueTotal());
                    overdue = overdue.add(snapshot.overdueTotal());
                    for (Sheet child : sheets.findByParentIdOrderByIdAsc(id)) {
                        todo.add(new String[] { child.getId(), id });
                    }
                }
                return new Consolidated(people, due.setScale(2), overdue.setScale(2));
            });
        }
    }

    @Transactional(readOnly = true)
    public Consolidated of(String sheetId) {
        int people = 0;
        BigDecimal due = BigDecimal.ZERO.setScale(2);
        BigDecimal overdue = BigDecimal.ZERO.setScale(2);
        for (String id : sheetAndDescendants(sheetId)) {
            RollupService.Snapshot snapshot = rollup.capture(id);
            people += snapshot.people().size();
            due = due.add(snapshot.dueTotal());
            overdue = overdue.add(snapshot.overdueTotal());
        }
        return new Consolidated(people, due.setScale(2), overdue.setScale(2));
    }

    /** The sheet and every sheet below it, each once (a loop of parents is not followed round). */
    private Set<String> sheetAndDescendants(String sheetId) {
        Set<String> seen = new LinkedHashSet<>();
        Deque<String> todo = new ArrayDeque<>();
        todo.add(sheetId);
        while (!todo.isEmpty()) {
            String id = todo.poll();
            if (!seen.add(id)) {
                continue;
            }
            for (Sheet child : sheets.findByParentIdOrderByIdAsc(id)) {
                todo.add(child.getId());
            }
        }
        return seen;
    }
}
