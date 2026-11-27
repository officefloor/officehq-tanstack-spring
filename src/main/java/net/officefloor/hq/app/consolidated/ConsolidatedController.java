package net.officefloor.hq.app.consolidated;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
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


    /**
     * The number of people (each person once across the tree: people whose names or aliases match, as
     * names are compared, are one person); the due-total and overdue-total over every person of the tree,
     * leaving out the single highest and the single lowest figure when three or more people have one (two
     * decimals); per
     * grade, the due-totals of the people on it on each sheet's today (retired people and n/a left out)
     * added up over the tree (two decimals); per claim status, how many claims of the tree have it; and how
     * many claims of the tree that count are overdue; and the settled-total, open-total and cut total over
     * every person of the tree, trimmed once like the due-total.
     */
    public record ConsolidatedView(int people, String dueTotal, String overdueTotal, Map<String, String> gradeDueTotals,
            Map<String, Integer> statusCounts, int overdueCount, String settledTotal, String openTotal,
            String cutTotal) {
    }

    private final RollupService rollup;
    private final SheetParentRepository parents;
    private final PersonRepository persons;
    private final ClaimRepository claims;
    private final SheetRepository sheets;
    private final net.officefloor.hq.app.grade.GradeService gradeList;

    public ConsolidatedController(RollupService rollup, SheetParentRepository parents, PersonRepository persons,
            ClaimRepository claims, SheetRepository sheets, net.officefloor.hq.app.grade.GradeService gradeList) {
        this.gradeList = gradeList;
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
        List<BigDecimal> dueFigures = new ArrayList<>();
        List<BigDecimal> overdueFigures = new ArrayList<>();
        List<BigDecimal> settledFigures = new ArrayList<>();
        List<BigDecimal> openFigures = new ArrayList<>();
        List<BigDecimal> cutFigures = new ArrayList<>();
        List<Set<String>> known = new ArrayList<>();
        Map<String, BigDecimal> grades = new LinkedHashMap<>();
        // The grades of every sheet of the tree: A, B and C, then those added, in the order met.
        for (String id : ids) {
            if (sheets.existsById(id)) {
                gradeList.grades(id).forEach(g -> grades.putIfAbsent(g, BigDecimal.ZERO.setScale(2)));
            } else {
                net.officefloor.hq.app.grade.GradeService.GRADES.forEach(g -> grades.putIfAbsent(g, BigDecimal.ZERO.setScale(2)));
            }
        }
        Map<String, Integer> statuses = new LinkedHashMap<>();
        for (ClaimStatus st : ClaimStatus.values()) {
            statuses.put(st.name(), 0);
        }
        int overdueCount = 0;
        for (String id : ids) {
            overdueCount += rollup.overdueCount(id);
            RollupService.Snapshot s = rollup.snapshot(id);
            s.people().values().forEach(f -> {
                if (!"n/a".equals(f.dueTotal())) {
                    dueFigures.add(new BigDecimal(f.dueTotal()));
                }
                overdueFigures.add(new BigDecimal(f.overdueTotal()));
                settledFigures.add(new BigDecimal(f.settledTotal()));
                openFigures.add(new BigDecimal(f.openTotal()));
            });
            Map<Long, BigDecimal> cuts = rollup.cutTotals(id);
            s.people().keySet().forEach(pid -> cutFigures.add(cuts.getOrDefault(pid, BigDecimal.ZERO)));
            LocalDate today = sheets.findById(id).map(Sheet::getToday).orElse(null);
            for (Person p : persons.findBySheetIdOrderByPositionAscIdAsc(id)) {
                RollupService.Figures f = s.people().get(p.getId());
                if (f != null) {
                    known.add(names(p));
                }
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
        return new ConsolidatedView(distinctPeople(known), RollupService.trimmedSum(dueFigures).toPlainString(),
                RollupService.trimmedSum(overdueFigures).toPlainString(), gradeDueTotals, statuses, overdueCount,
                RollupService.trimmedSum(settledFigures).toPlainString(),
                RollupService.trimmedSum(openFigures).toPlainString(),
                RollupService.trimmedSum(cutFigures).toPlainString());
    }

    /** A person's name and aliases as names are compared: trimmed, ignoring case. */
    private static Set<String> names(Person p) {
        Set<String> names = new HashSet<>();
        names.add(key(p.getName()));
        p.getAliases().forEach(a -> names.add(key(a)));
        names.remove("");
        return names;
    }

    private static String key(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * How many people there are when people whose names or aliases match are one person (a match joins
     * them however it is reached: through a third person too).
     */
    static int distinctPeople(List<Set<String>> known) {
        int[] root = new int[known.size()];
        for (int i = 0; i < root.length; i++) {
            root[i] = i;
        }
        Map<String, Integer> owner = new HashMap<>();
        for (int i = 0; i < known.size(); i++) {
            for (String n : known.get(i)) {
                Integer j = owner.putIfAbsent(n, i);
                if (j != null) {
                    root[find(root, i)] = find(root, j);
                }
            }
        }
        int count = 0;
        for (int i = 0; i < root.length; i++) {
            if (find(root, i) == i) {
                count++;
            }
        }
        return count;
    }

    private static int find(int[] root, int i) {
        while (root[i] != i) {
            root[i] = root[root[i]];
            i = root[i];
        }
        return i;
    }
}
