package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.history.SheetAsOf;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A sheet's consolidated figures: over the sheet and all its descendants (its children are the
 * sheets naming it as their parent, and so on down), the number of people — each person once across
 * the tree: people whose names or aliases match (as names are compared) are one person — and the
 * due-total and overdue-total: every person's figure (as their sheet shows it) over the whole tree,
 * trimmed once (the single highest and lowest left out when three or more have one); likewise the
 * settled-total, open-total and cut total (every person's, 0.00 when none). A sheet with
 * no children has its own figures.
 */
@Service
public class ConsolidatedService {

    /** The grades a person can hold, and the statuses a claim is shown in, as the figures list them. */
    public static final List<String> GRADES = List.of("A", "B", "C");
    public static final List<ClaimStatus> STATUSES = List.of(ClaimStatus.DRAFT, ClaimStatus.OPEN,
            ClaimStatus.PENDING, ClaimStatus.SETTLED, ClaimStatus.VOID, ClaimStatus.REVIEW);

    /** Also, per grade, the due-totals of the people on it today (retired people left out; an n/a
     *  due-total adds nothing) added up over the tree, per status the number of claims in it, and the
     *  number of overdue claims that count (as each sheet's overdue count works them out) over the tree. */
    public record Consolidated(int people, BigDecimal dueTotal, BigDecimal overdueTotal,
            Map<String, BigDecimal> gradeDueTotals, Map<String, Integer> statusCounts, int overdueCount,
            BigDecimal settledTotal, BigDecimal openTotal, BigDecimal cutTotal) {
    }

    /** The figures being added up over the sheets of a tree. */
    private final class Tally {
        /** Each person's keys (name and aliases), one entry per person of each sheet. */
        final List<Set<String>> people = new ArrayList<>();
        final List<BigDecimal> due = new ArrayList<>();
        final List<BigDecimal> overdue = new ArrayList<>();
        final List<BigDecimal> settled = new ArrayList<>();
        final List<BigDecimal> open = new ArrayList<>();
        final List<BigDecimal> cut = new ArrayList<>();
        final Map<String, BigDecimal> grades = new LinkedHashMap<>();
        final Map<String, Integer> statuses = new LinkedHashMap<>();
        int overdueCount;

        Tally() {
            GRADES.forEach(g -> grades.put(g, BigDecimal.ZERO.setScale(2)));
            STATUSES.forEach(s -> statuses.put(s.name(), 0));
        }

        void add(String id) {
            RollupService.Snapshot snapshot = rollup.capture(id);
            snapshot.people().values().forEach(f -> {
                if (f.dueTotal() != null) {
                    due.add(f.dueTotal());
                }
                overdue.add(f.overdueTotal());
            });
            // every person's settled-total, open-total and cut total (0.00 when none), trimmed once over the tree
            Map<Long, RollupService.SettledOpen> split = rollup.settledOpen(id);
            Map<Long, BigDecimal> cuts = rollup.cutTotals(id);
            for (Long personId : snapshot.people().keySet()) {
                RollupService.SettledOpen so = split.get(personId);
                settled.add(so == null ? BigDecimal.ZERO.setScale(2) : so.settled());
                open.add(so == null ? BigDecimal.ZERO.setScale(2) : so.open());
                cut.add(cuts.getOrDefault(personId, BigDecimal.ZERO).setScale(2));
            }
            LocalDate today = sheets.findById(id).map(Sheet::getToday).orElse(null);
            List<Claim> all = claims.findBySheetIdOrderByIdDesc(id);
            for (Person person : persons.findBySheetIdOrderByListPositionAscIdAsc(id)) {
                if (today != null) {
                    overdueCount += (int) all.stream().filter(c -> c.getPersonId().equals(person.getId()))
                            .filter(c -> RollupService.countsLive(person, c, today))
                            .filter(c -> c.getStatus().counts())
                            .filter(c -> rollup.overdue(id, person, c, today)).count();
                }
                if (snapshot.people().containsKey(person.getId())) {
                    people.add(person.keys());
                }
                if (person.isRetired()) {
                    continue;
                }
                RollupService.Figures f = snapshot.people().get(person.getId());
                String grade = person.gradeOn(today);
                if (f == null || f.dueTotal() == null || grade == null) {
                    continue;
                }
                grades.merge(grade, f.dueTotal(), BigDecimal::add);
            }
            for (Claim claim : all) {
                statuses.computeIfPresent(claim.getStatus().name(), (k, n) -> n + 1);
            }
        }

        Consolidated result() {
            Map<String, BigDecimal> g = new LinkedHashMap<>();
            grades.forEach((k, v) -> g.put(k, v.setScale(2)));
            return new Consolidated(distinctPeople(), RollupService.Snapshot.trimmedSum(due).setScale(2),
                    RollupService.Snapshot.trimmedSum(overdue).setScale(2), g, statuses, overdueCount,
                    RollupService.Snapshot.trimmedSum(settled).setScale(2),
                    RollupService.Snapshot.trimmedSum(open).setScale(2),
                    RollupService.Snapshot.trimmedSum(cut).setScale(2));
        }

        /** The number of distinct people: those sharing a key, directly or through others, are one. */
        int distinctPeople() {
            int n = people.size();
            int[] parent = new int[n];
            for (int i = 0; i < n; i++) {
                parent[i] = i;
            }
            Map<String, Integer> byKey = new HashMap<>();
            for (int i = 0; i < n; i++) {
                for (String key : people.get(i)) {
                    Integer j = byKey.putIfAbsent(key, i);
                    if (j != null) {
                        parent[find(parent, i)] = find(parent, j);
                    }
                }
            }
            int count = 0;
            for (int i = 0; i < n; i++) {
                if (find(parent, i) == i) {
                    count++;
                }
            }
            return count;
        }

        private static int find(int[] parent, int i) {
            while (parent[i] != i) {
                parent[i] = parent[parent[i]];
                i = parent[i];
            }
            return i;
        }
    }

    private final RollupService rollup;
    private final SheetRepository sheets;
    private final SheetAsOf sheetAsOf;

    private final PersonRepository persons;
    private final ClaimRepository claims;

    private final net.officefloor.hq.app.grade.GradeService gradeService;

    public ConsolidatedService(RollupService rollup, SheetRepository sheets, SheetAsOf sheetAsOf,
            PersonRepository persons, ClaimRepository claims, net.officefloor.hq.app.grade.GradeService gradeService) {
        this.gradeService = gradeService;
        this.persons = persons;
        this.claims = claims;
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
                Tally tally = new Tally();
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
                    tally.add(id);
                    for (Sheet child : sheets.findByParentIdOrderByIdAsc(id)) {
                        todo.add(new String[] { child.getId(), id });
                    }
                }
                return tally.result();
            });
        }
    }

    @Transactional(readOnly = true)
    public Consolidated of(String sheetId) {
        Tally tally = new Tally();
        for (String id : sheetAndDescendants(sheetId)) {
            tally.add(id);
        }
        return tally.result();
    }

    /**
     * Compare a sheet with another: one line per grade, {@code <grade> <this> <other>}, each the
     * grade's due-total as the sheet's own summary shows it (that sheet alone, retired people left
     * out); 0.00 for a grade a sheet has no one on. Every grade of either sheet is listed. A sheet that does not exist gives no lines.
     */
    @Transactional(readOnly = true)
    public List<String> compare(String sheetId, String otherId) {
        if (sheets.findById(sheetId).isEmpty() || sheets.findById(otherId).isEmpty()) {
            return List.of();
        }
        Tally mine = new Tally();
        mine.add(sheetId);
        Tally theirs = new Tally();
        theirs.add(otherId);
        Map<String, BigDecimal> a = mine.result().gradeDueTotals();
        Map<String, BigDecimal> b = theirs.result().gradeDueTotals();
        List<String> lines = new ArrayList<>();
        // A, B and C, then the grades added to either sheet, then every other grade either sheet has someone on
        Set<String> all = new LinkedHashSet<>(GRADES);
        all.addAll(gradeService.grades(sheetId));
        all.addAll(gradeService.grades(otherId));
        all.addAll(a.keySet());
        all.addAll(b.keySet());
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        for (String g : all) {
            lines.add(g + " " + a.getOrDefault(g, zero).toPlainString() + " " + b.getOrDefault(g, zero).toPlainString());
        }
        return lines;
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
