package net.officefloor.hq.app.due;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
 * each person counted once across the tree (people whose names or aliases match, as names are
 * compared, are one person); the due-total and overdue-total: every person's figure over all the
 * sheets of the tree added up, leaving out the single highest and the single lowest when three or
 * more have one (the trim applied once over the whole tree, as a sheet applies it to its own); the
 * settled-total, open-total and cut total likewise trimmed once over every person of the tree (a
 * person with no cut counting 0.00). Per grade, the due-totals of the people on that grade on their
 * sheet's today (retired people left out, as the summary does), added up over the tree; per status,
 * the number of claims in that status over the tree; the number of overdue counted claims over the tree. While an as-of date is shown, every sheet of the tree is read as it
 * stood at the end of that date, with the date as its today (see the as-of filter).
 */
@Service
public class ConsolidatedService {

    public record Consolidated(int people, BigDecimal total, BigDecimal overdueTotal,
            Map<Grade, BigDecimal> grades, Map<ClaimStatus, Integer> statuses, int overdueCount,
            BigDecimal settledTotal, BigDecimal openTotal, BigDecimal cutTotal) {
    }

    private final SheetService sheets;
    private final PersonService people;
    private final DueService dues;
    private final ClaimService claims;

    private final net.officefloor.hq.app.grade.GradeCatalog catalog;

    public ConsolidatedService(SheetService sheets, PersonService people, DueService dues, ClaimService claims,
            net.officefloor.hq.app.grade.GradeCatalog catalog) {
        this.catalog = catalog;
        this.sheets = sheets;
        this.people = people;
        this.dues = dues;
        this.claims = claims;
    }

    @Transactional(readOnly = true)
    public Consolidated consolidated(String sheet) {
        Map<Grade, BigDecimal> grades = new java.util.LinkedHashMap<>();
        for (Grade g : catalog.ofAll(family(sheet))) {
            grades.put(g, BigDecimal.ZERO);
        }
        Map<ClaimStatus, Integer> statuses = new EnumMap<>(ClaimStatus.class);
        for (ClaimStatus st : ClaimStatus.values()) {
            statuses.put(st, 0);
        }
        List<BigDecimal> dueFigures = new ArrayList<>();
        List<BigDecimal> overdueFigures = new ArrayList<>();
        List<BigDecimal> settledFigures = new ArrayList<>();
        List<BigDecimal> openFigures = new ArrayList<>();
        List<BigDecimal> cutFigures = new ArrayList<>();
        List<List<String>> keysOfPeople = new ArrayList<>();
        int overdueCount = 0;
        for (String s : family(sheet)) {
            var list = people.list(s);
            Map<Long, List<String>> aliasesOf = people.aliases(s);
            for (Person p : list) {
                List<String> keys = new ArrayList<>();
                keys.add(Person.keyOf(p.getName()));
                for (String a : aliasesOf.getOrDefault(p.getId(), List.of())) {
                    keys.add(Person.keyOf(a));
                }
                keysOfPeople.add(keys);
            }
            DueService.Dues d = dues.dues(s);
            overdueCount += d.totalOverdue().count();
            dueFigures.addAll(d.people().values());
            settledFigures.addAll(d.settled().values());
            openFigures.addAll(d.open().values());
            Map<Long, BigDecimal> cuts = dues.cutTotals(s);
            for (Person p : list) {
                cutFigures.add(cuts.getOrDefault(p.getId(), BigDecimal.ZERO).setScale(2));
            }
            d.peopleOverdue().values().forEach(o -> overdueFigures.add(o.total()));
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
        int count = distinctPeople(keysOfPeople);
        BigDecimal total = DueService.trimmed(dueFigures);
        BigDecimal overdue = DueService.trimmed(overdueFigures);
        return new Consolidated(count, total, overdue, grades, statuses, overdueCount,
                DueService.trimmed(settledFigures), DueService.trimmed(openFigures), DueService.trimmed(cutFigures));
    }

    /**
     * The number of distinct people, given each person's name and alias keys: people sharing a key
     * (directly or through others) are one person.
     */
    private static int distinctPeople(List<List<String>> keysOfPeople) {
        int[] parent = new int[keysOfPeople.size()];
        for (int i = 0; i < parent.length; i++) {
            parent[i] = i;
        }
        Map<String, Integer> firstWith = new HashMap<>();
        int groups = parent.length;
        for (int i = 0; i < parent.length; i++) {
            for (String key : keysOfPeople.get(i)) {
                Integer j = firstWith.putIfAbsent(key, i);
                if (j != null) {
                    int a = root(parent, i);
                    int b = root(parent, j);
                    if (a != b) {
                        parent[a] = b;
                        groups--;
                    }
                }
            }
        }
        return groups;
    }

    private static int root(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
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
