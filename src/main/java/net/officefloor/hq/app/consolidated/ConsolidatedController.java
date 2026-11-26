package net.officefloor.hq.app.consolidated;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetParentRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Consolidated figures over a sheet and all its descendants, as the store holds them now — or, asked
 * with an as-of date, every sheet of the tree as it stood at the end of that day, that date its today
 * (see {@code AsOfFilter}).
 */
@RestController
@RequestMapping("/api/consolidated")
public class ConsolidatedController {

    /** The number of people, and each sheet's due-total and overdue-total added up (two decimals). */
    public record ConsolidatedView(int people, String dueTotal, String overdueTotal) {
    }

    private final RollupService rollup;
    private final SheetParentRepository parents;

    public ConsolidatedController(RollupService rollup, SheetParentRepository parents) {
        this.rollup = rollup;
        this.parents = parents;
    }

    @GetMapping("/{sheetId}")
    @Transactional(readOnly = true)
    public ConsolidatedView consolidated(@PathVariable String sheetId) {
        List<String> ids = new ArrayList<>();
        ids.add(sheetId);
        ids.addAll(parents.descendants(sheetId));
        int people = 0;
        BigDecimal due = BigDecimal.ZERO.setScale(2);
        BigDecimal overdue = BigDecimal.ZERO.setScale(2);
        for (String id : ids) {
            RollupService.Snapshot s = rollup.snapshot(id);
            people += s.people().size();
            due = due.add(new BigDecimal(s.dueTotal()));
            overdue = overdue.add(new BigDecimal(s.overdueTotal()));
        }
        return new ConsolidatedView(people, due.toPlainString(), overdue.toPlainString());
    }
}
