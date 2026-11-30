package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;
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

    public ConsolidatedService(RollupService rollup, SheetRepository sheets) {
        this.rollup = rollup;
        this.sheets = sheets;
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
