package net.officefloor.hq.app.consolidated;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetParentRepository;
import net.officefloor.hq.app.sheet.SheetRepository;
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

    /** The grades the consolidated figures break the due-totals down by. */
    static final List<String> GRADES = List.of("A", "B", "C");

    /**
     * The number of people, and each sheet's due-total and overdue-total added up (two decimals); per
     * grade, the due-totals of the people on it on each sheet's today (retired people and n/a left out)
     * added up over the tree (two decimals); and per claim status, how many claims of the tree have it.
     */
    public record ConsolidatedView(int people, String dueTotal, String overdueTotal, Map<String, String> gradeDueTotals,
            Map<String, Integer> statusCounts) {
    }

    private final RollupService rollup;
    private final SheetParentRepository parents;
    private final PersonRepository persons;
    private final ClaimRepository claims;
    private final SheetRepository sheets;

    public ConsolidatedController(RollupService rollup, SheetParentRepository parents, PersonRepository persons,
            ClaimRepository claims, SheetRepository sheets) {
        this.rollup = rollup;
        this.parents = parents;
        this.persons = persons;
        this.claims = claims;
        this.sheets = sheets;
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
        Map<String, BigDecimal> grades = new LinkedHashMap<>();
        GRADES.forEach(g -> grades.put(g, BigDecimal.ZERO.setScale(2)));
        Map<String, Integer> statuses = new LinkedHashMap<>();
        for (ClaimStatus st : ClaimStatus.values()) {
            statuses.put(st.name(), 0);
        }
        for (String id : ids) {
            RollupService.Snapshot s = rollup.snapshot(id);
            people += s.people().size();
            due = due.add(new BigDecimal(s.dueTotal()));
            overdue = overdue.add(new BigDecimal(s.overdueTotal()));
            LocalDate today = sheets.findById(id).map(Sheet::getToday).orElse(null);
            for (Person p : persons.findBySheetIdOrderByPositionAscIdAsc(id)) {
                RollupService.Figures f = s.people().get(p.getId());
                if (p.isRetired() || f == null || "n/a".equals(f.dueTotal())) {
                    continue;
                }
                grades.computeIfPresent(p.gradeOn(today), (g, t) -> t.add(new BigDecimal(f.dueTotal())));
            }
            for (Claim c : claims.findBySheetIdOrderByIdDesc(id)) {
                statuses.merge(c.getStatus().name(), 1, Integer::sum);
            }
        }
        Map<String, String> gradeDueTotals = new LinkedHashMap<>();
        grades.forEach((g, t) -> gradeDueTotals.put(g, t.setScale(2).toPlainString()));
        return new ConsolidatedView(people, due.toPlainString(), overdue.toPlainString(), gradeDueTotals, statuses);
    }
}
