package net.officefloor.hq.app.sheet;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.PersonSnapshot;
import net.officefloor.hq.app.person.PersonSnapshotRepository;
import net.officefloor.hq.app.role.Delegations;
import net.officefloor.hq.app.role.Permission;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.role.SheetRole;
import net.officefloor.hq.app.role.SheetRoleRepository;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Sheets. Each sheet carries its own "today" ({@link #today(String)}): any feature that decides
 * something by date, or defaults a date, asks for the sheet's today here and never reads the real
 * clock. The real clock is only used once, to start a new sheet's today at the real date.
 */
@Service
public class SheetService {

    private final SheetRepository sheets;
    private final Clock clock;
    private final RollupService rollup;
    private final SheetRoleRepository roles;
    private final ApplicationEventPublisher events;
    private final Delegations delegations;
    private final Audit audit;
    private final PersonSnapshotRepository snapshots;
    private final net.officefloor.hq.app.person.PersonRepository people;
    /** The role service (it depends on this one, so it is looked up when needed). */
    private final ObjectProvider<RoleService> roleService;

    public SheetService(SheetRepository sheets, RollupService rollup, SheetRoleRepository roles,
            ApplicationEventPublisher events, Delegations delegations, Audit audit,
            PersonSnapshotRepository snapshots, net.officefloor.hq.app.person.PersonRepository people,
            ObjectProvider<RoleService> roleService) {
        this.roleService = roleService;
        this.people = people;
        this.snapshots = snapshots;
        this.audit = audit;
        this.delegations = delegations;
        this.events = events;
        this.rollup = rollup;
        this.roles = roles;
        this.sheets = sheets;
        this.clock = Clock.systemDefaultZone();
    }

    /** Load a sheet by id; an id never used before starts a new, empty sheet. */
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> create(id, user));
    }

    /** The sheet and all its descendants (its children, their children, and so on), the sheet
     *  first; each sheet once, even should the parent links loop. */
    @Transactional(readOnly = true)
    public java.util.List<String> withDescendants(String id) {
        java.util.List<String> out = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<String> todo = new java.util.ArrayDeque<>();
        todo.add(id);
        seen.add(id);
        while (!todo.isEmpty()) {
            String at = todo.poll();
            out.add(at);
            for (String child : sheets.findIdsByParentId(at)) {
                if (seen.add(child)) {
                    todo.add(child);
                }
            }
        }
        return out;
    }

    /** The sheet's tree: the sheet, its ancestors (by their parent links), and the descendants of
     *  each of them, among the sheets that exist; each sheet once, even should the links loop. */
    @Transactional(readOnly = true)
    public java.util.Set<String> tree(String id) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        java.util.List<String> tops = new java.util.ArrayList<>();
        tops.add(id);
        String at = sheets.findById(id).map(Sheet::getParentId).orElse(null);
        while (at != null && !tops.contains(at) && sheets.existsById(at)) {
            tops.add(at);
            at = sheets.findById(at).map(Sheet::getParentId).orElse(null);
        }
        for (String top : tops) {
            if (!out.contains(top)) {
                out.addAll(withDescendants(top));
            }
        }
        return out;
    }

    /** The people of the sheet's whole tree as CSV: a header line {@code sheet,name,grade,due-total},
     *  then one line per person (retired included) — this sheet's people first in list order, then
     *  those of the tree's other sheets by sheet id, each in its list order. The grade is the one in
     *  force on that sheet's today; the due-total as the list shows it (n/a when there is none). */
    @Transactional(readOnly = true)
    public String treeCsv(String id) {
        java.util.List<String> order = new java.util.ArrayList<>();
        order.add(id);
        tree(id).stream().filter(s -> !s.equals(id)).sorted().forEach(order::add);
        StringBuilder out = new StringBuilder("sheet,name,grade,due-total\n");
        for (String sheetId : order) {
            java.util.Optional<Sheet> sheet = sheets.findById(sheetId);
            if (sheet.isEmpty()) {
                continue;
            }
            LocalDate today = sheet.get().getToday();
            RollupService.Snapshot figures = rollup.snapshot(sheetId);
            for (net.officefloor.hq.app.person.Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
                RollupService.Figures f = figures.people().get(p.getId());
                java.math.BigDecimal due = f == null ? null : f.due();
                out.append(csvField(sheetId)).append(',')
                        .append(csvField(p.getName())).append(',')
                        .append(csvField(p.gradeOn(today))).append(',')
                        .append(due == null ? "n/a" : due.setScale(2, java.math.RoundingMode.HALF_EVEN).toPlainString())
                        .append('\n');
            }
        }
        return out.toString();
    }

    /** A CSV field: wrapped in double quotes (inner quotes doubled) when it holds a comma, a quote
     *  or a line break. */
    private static String csvField(String value) {
        String v = value == null ? "" : value;
        return v.matches("(?s).*[\",\r\n].*") ? '"' + v.replace("\"", "\"\"") + '"' : v;
    }

    /** The consolidated figures over the sheet and its descendants: the people on them (people
     *  whose names or aliases match, as names are compared, counted once), and the due- and
     *  overdue-totals of every person on them added up, the single highest and single lowest
     *  figure over the whole tree left out when three or more have one (plain, two decimals); the
     *  settled-, open- and cut totals of every person on them added up, each trimmed the same way once
     *  over the tree; per grade,
     *  the due-totals of the people on it (retired people left out, n/a adding nothing) added up; per status, the
     *  count of claims in it. */
    public record Consolidated(int people, String dueTotal, String overdueTotal,
            java.util.Map<String, String> gradeDueTotals, java.util.Map<String, Integer> statusCounts,
            String settledTotal, String openTotal, String cutTotal) {
    }

    /** The consolidated figures as they stand now. */
    @Transactional(readOnly = true)
    public Consolidated consolidated(String id) {
        return consolidated(id, null);
    }

    /** The consolidated figures as they stand now ({@code day} null), or as of {@code day}: every
     *  sheet of the tree (its descendants as linked now) as it stood at the end of that day, the day
     *  standing in for each sheet's today. */
    @Transactional(readOnly = true)
    public Consolidated consolidated(String id, LocalDate day) {
        java.util.Map<String, java.math.BigDecimal> gradeDue = new java.util.TreeMap<>();
        java.util.Map<String, Integer> statusCounts = new java.util.LinkedHashMap<>();
        for (net.officefloor.hq.app.claim.ClaimStatus s : net.officefloor.hq.app.claim.ClaimStatus.values()) {
            statusCounts.put(s.name(), 0);
        }
        // The trim applies once over every person's figure in the tree; people whose names or
        // aliases match (as names are compared) count as one person.
        java.util.List<java.math.BigDecimal> dueFigures = new java.util.ArrayList<>();
        java.util.List<java.math.BigDecimal> overdueFigures = new java.util.ArrayList<>();
        java.util.List<java.math.BigDecimal> settledFigures = new java.util.ArrayList<>();
        java.util.List<java.math.BigDecimal> openFigures = new java.util.ArrayList<>();
        java.util.List<java.math.BigDecimal> cutFigures = new java.util.ArrayList<>();
        java.util.List<java.util.Set<String>> persons = new java.util.ArrayList<>();
        for (String sheet : withDescendants(id)) {
            RollupService.Snapshot figures = day == null ? rollup.snapshot(sheet) : rollup.snapshotAsOf(sheet, day);
            for (RollupService.Figures f : figures.people().values()) {
                if (f.due() != null) {
                    dueFigures.add(f.due());
                }
                overdueFigures.add(f.overdue());
                settledFigures.add(f.settledTotal());
                openFigures.add(f.openTotal());
                cutFigures.add(f.cutTotal());
                java.util.Set<String> keys = new java.util.HashSet<>();
                keys.add(nameKey(f.name()));
                f.aliases().forEach(a -> keys.add(nameKey(a)));
                java.util.Iterator<java.util.Set<String>> it = persons.iterator();
                while (it.hasNext()) {
                    java.util.Set<String> other = it.next();
                    if (!java.util.Collections.disjoint(other, keys)) {
                        keys.addAll(other);
                        it.remove();
                    }
                }
                persons.add(keys);
            }
            figures.gradeDue().forEach((g, d) -> {
                if (g != null) {
                    gradeDue.merge(g, d, java.math.BigDecimal::add);
                }
            });
            figures.statusCounts().forEach((s, n) -> statusCounts.merge(s.name(), n, Integer::sum));
        }
        int count = persons.size();
        java.math.BigDecimal due = RollupService.trimmedSum(dueFigures).setScale(2);
        java.math.BigDecimal overdue = RollupService.trimmedSum(overdueFigures).setScale(2);
        java.util.Map<String, String> gradeDueTotals = new java.util.TreeMap<>();
        gradeDue.forEach((g, d) -> gradeDueTotals.put(g, d.setScale(2).toPlainString()));
        return new Consolidated(count, due.toPlainString(), overdue.toPlainString(), gradeDueTotals, statusCounts,
                RollupService.trimmedSum(settledFigures).setScale(2).toPlainString(),
                RollupService.trimmedSum(openFigures).setScale(2).toPlainString(),
                RollupService.trimmedSum(cutFigures).setScale(2).toPlainString());
    }

    /** The steward's dashboard counts over the sheet's descendants (the sheet itself left out):
     *  their PENDING claims, their REVIEW claims and their overdue claims that count. */
    public record DescendantCounts(int pending, int review, int overdue) {
    }

    /** The dashboard counts over every descendant of the sheet (as linked now), the sheet itself
     *  left out: as they stand now ({@code day} null), or each as it stood at the end of {@code day}. */
    @Transactional(readOnly = true)
    public DescendantCounts descendantCounts(String id, LocalDate day) {
        int pending = 0;
        int review = 0;
        int overdue = 0;
        for (String sheet : withDescendants(id)) {
            if (sheet.equals(id)) {
                continue;
            }
            RollupService.Snapshot figures = day == null ? rollup.snapshot(sheet) : rollup.snapshotAsOf(sheet, day);
            pending += figures.statusCounts().getOrDefault(net.officefloor.hq.app.claim.ClaimStatus.PENDING, 0);
            review += figures.statusCounts().getOrDefault(net.officefloor.hq.app.claim.ClaimStatus.REVIEW, 0);
            for (RollupService.Figures f : figures.people().values()) {
                overdue += f.overdueCount();
            }
        }
        return new DescendantCounts(pending, review, overdue);
    }

    /** This sheet compared with another, one line per grade (in grade order):
     *  {@code <grade> <this sheet's due-total> <the other's>}, each the summary's due-total for the
     *  grade (people not retired on it added up, n/a adding nothing; 0.00 for a grade nobody holds).
     *  Taken now ({@code day} null) or as of {@code day}. A sheet that does not exist gives no lines. */
    @Transactional(readOnly = true)
    public java.util.List<String> compare(String id, String other, LocalDate day,
            java.util.List<String> grades) {
        if (other == null || other.isBlank() || !sheets.existsById(other) || !sheets.existsById(id)) {
            return java.util.List.of();
        }
        java.util.Map<String, java.math.BigDecimal> mine = gradeDue(id, day);
        java.util.Map<String, java.math.BigDecimal> theirs = gradeDue(other, day);
        java.math.BigDecimal zero = java.math.BigDecimal.ZERO.setScale(2);
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (String g : grades) {
            lines.add(g + " " + mine.getOrDefault(g, zero).setScale(2).toPlainString() + " "
                    + theirs.getOrDefault(g, zero).setScale(2).toPlainString());
        }
        return lines;
    }

    private java.util.Map<String, java.math.BigDecimal> gradeDue(String id, LocalDate day) {
        return (day == null ? rollup.snapshot(id) : rollup.snapshotAsOf(id, day)).gradeDue();
    }

    /** One person found by a tree search: their sheet, name, grade in force on that sheet's today
     *  (null when unknown) and due-total (plain, two decimals, or n/a). */
    public record Found(String sheet, String name, String grade, String dueTotal) {
    }

    /** Every person on the sheet and every other sheet of its tree whose name or an alias contains
     *  the text (case ignored; blank finds everyone): the sheet's own people first in list order,
     *  then the other sheets' by sheet id, each sheet's in its list order. Not dated. */
    @Transactional(readOnly = true)
    public java.util.List<Found> search(String id, String text) {
        String needle = text == null ? "" : text.trim().toLowerCase(java.util.Locale.ROOT);
        java.util.List<String> order = new java.util.ArrayList<>();
        order.add(id);
        tree(id).stream().filter(s -> !s.equals(id)).sorted().forEach(order::add);
        java.util.List<Found> out = new java.util.ArrayList<>();
        for (String sheet : order) {
            RollupService.Snapshot figures = rollup.snapshot(sheet);
            LocalDate sheetToday = today(sheet);
            java.util.Map<Long, net.officefloor.hq.app.person.Person> byId = new java.util.HashMap<>();
            people.findBySheetIdOrderByPositionAscIdAsc(sheet).forEach(p -> byId.put(p.getId(), p));
            figures.people().forEach((personId, f) -> {
                net.officefloor.hq.app.person.Person p = byId.get(personId);
                boolean matches = needle.isEmpty() || matches(p == null ? f.name() : p.getName(), needle)
                        || (p != null && p.getAliases().stream().anyMatch(a -> matches(a, needle)));
                if (matches) {
                    out.add(new Found(sheet, f.name(), p == null ? null : p.gradeOn(sheetToday), f.due() == null ? "n/a" : f.due().toPlainString()));
                }
            });
        }
        return out;
    }

    /** A name as names are compared: trimmed, case ignored. */
    private static String nameKey(String name) {
        return name == null ? "" : name.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static boolean matches(String name, String needle) {
        return name != null && name.toLowerCase(java.util.Locale.ROOT).contains(needle);
    }

    /** The sheet's today: the date every date decision and default date on the sheet uses. */
    @Transactional(readOnly = true)
    public LocalDate today(String sheetId) {
        return sheets.findById(sheetId).map(Sheet::getToday).orElseGet(() -> LocalDate.now(clock));
    }

    /** Every grade on the sheet, in order (A, B and C on a sheet not yet started). */
    @Transactional(readOnly = true)
    public java.util.List<String> grades(String id) {
        return sheets.findById(id).map(Sheet::gradeList).orElse(Sheet.BASE_GRADES);
    }

    /** Whether the code is a grade on the sheet. */
    @Transactional(readOnly = true)
    public boolean isGrade(String id, String grade) {
        return grade != null && grades(id).contains(grade);
    }

    /** Refuses anything that is not a grade on the sheet. */
    public void requireGrade(String id, String grade) {
        if (!isGrade(id, grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a grade: " + grade);
        }
    }

    /** Whether the grade is retired on the sheet. */
    @Transactional(readOnly = true)
    public boolean isGradeRetired(String id, String grade) {
        return sheets.findById(id).map(s -> s.isGradeRetired(grade)).orElse(false);
    }

    /** Refuses any change to an archived sheet, and any change by a user whose role on the sheet
     *  is viewer: a viewer may change nothing (unless acting as a steward by delegation).
     *  Every change to a sheet passes here (through {@link #lock} or directly) before it writes. */
    @Transactional(readOnly = true)
    public void requireWriter(String id, String user) {
        if (sheets.findArchivedById(id).orElse(false)) {
            throw archivedRefusal();
        }
        boolean viewer = roles.findBySheetIdAndUserName(id, user).map(SheetRole::getRole)
                .filter(r -> r == Role.VIEWER).isPresent();
        if (viewer && delegations.actingFor(id, user).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "A viewer may change nothing");
        }
    }

    /** Change the sheet's today. First a SNAPSHOT line per person records their due-total on the
     *  day being left, and keeps it as the person's snapshot line. Once it is set, {@link TodayChanged} is published (periods past
     *  their grace days close on it), then the figures moved are recorded. */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        requireWriter(id, user);
        // The permission matrix decides which roles may change the sheet's today.
        roleService.getObject().requireAllowed(id, user, Permission.TODAY,
                "Your role may not change the sheet's today");
        Sheet sheet = lock(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        // Each person's due-total as it stood on the day being left, in list order.
        LocalDate left = sheet.getToday();
        // While the score log is on, each person's score on the day being left, in list order.
        if (sheet.isScoreLog()) {
            before.people().values().forEach(f -> audit.recordOnCommit("SCORE sheet=" + id + " by=" + user
                    + " name=" + f.name() + " score=" + f.score().toPlainString()));
        }
        before.people().forEach((personId, f) -> {
            String due = f.due() == null ? "n/a" : f.due().toPlainString();
            snapshots.save(new PersonSnapshot(id, personId, left, due, today));
            audit.recordOnCommit("SNAPSHOT sheet=" + id + " by=" + user + " name=" + f.name() + " due-total=" + due);
        });
        sheet.setToday(today);
        Sheet saved = sheets.saveAndFlush(sheet);
        events.publishEvent(new TodayChanged(id, user, today, saved.getGraceDays()));
        rollup.recordChanges(id, user, before);
        return saved;
    }

    /** Lock the sheet (creating it if new) until the caller's transaction ends. Changes that must
     *  not interleave on one sheet, such as giving out claim numbers, take this lock first. */
    @Transactional
    public Sheet lock(String id, String user) {
        requireWriter(id, user);
        // Lock before anything reads the sheet: a copy read earlier in the transaction would be
        // returned as it was, without the changes committed while this one waited for the lock.
        Sheet sheet = sheets.findLockedById(id).orElseGet(() -> {
            create(id, user);
            return sheets.findLockedById(id).orElseThrow();
        });
        if (sheet.isArchived()) {
            throw archivedRefusal();
        }
        return sheet;
    }

    /** Archive the sheet: only a steward (in their own right or by delegation) may, and an archived
     *  sheet cannot be archived again. Audited as SHEET_ARCHIVED. */
    @Transactional
    public Sheet archive(String id, String user) {
        Sheet sheet = lock(id, user);
        Role own = delegations.ownRole(id, user);
        if (own != Role.STEWARD && delegations.actingFor(id, user).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward may archive the sheet");
        }
        sheet.archive();
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.recordOnCommit("SHEET_ARCHIVED sheet=" + id + " by=" + user);
        return saved;
    }

    private static ResponseStatusException archivedRefusal() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "The sheet is archived");
    }

    /** Give out the sheet's next claim number. The sheets of a tree share one sheet-wide sequence:
     *  the number is the next after the last given anywhere in the sheet's tree (1 first). The
     *  sheet, and the top of its tree, stay locked until the caller's transaction ends, so two
     *  claims opened at once in the tree never share a number. */
    @Transactional
    public long nextClaimNumber(String id, String user) {
        Sheet sheet = lock(id, user);
        // Serialise numbering across the tree on its top sheet (each sheet is locked first, then
        // the top, so the order is always the same).
        String top = id;
        java.util.Set<String> seen = new java.util.HashSet<>(java.util.List.of(id));
        for (String at = sheet.getParentId(); at != null && seen.add(at); ) {
            java.util.Optional<String> parent = sheets.findById(at).map(Sheet::getParentId);
            if (parent.isEmpty()) {
                break;
            }
            top = at;
            at = parent.get();
        }
        if (!top.equals(id)) {
            sheets.findLockedById(top);
        }
        Long last = sheets.maxLastClaimNumber(tree(id));
        long number = sheet.nextClaimNumber(last == null ? 0 : last);
        sheets.saveAndFlush(sheet);
        return number;
    }

    /** The fiscal year (FY{@code yyyy}, by the calendar year it starts in) a day falls in on the
     *  sheet, by the sheet's fiscal start month. */
    public int fiscalYearOf(String id, LocalDate day) {
        int start = sheets.findById(id).map(Sheet::getFiscalStartMonth).orElse(1);
        return day.getMonthValue() >= start ? day.getYear() : day.getYear() - 1;
    }

    /** Give out the sheet's next claim number within a fiscal year. The sheets of a tree share one
     *  sequence per fiscal year: the number is the next after the last given in that year anywhere
     *  in the sheet's tree (1 first). Locked as {@link #nextClaimNumber} is. */
    @Transactional
    public long nextFiscalClaimNumber(String id, String user, int year) {
        lock(id, user);
        String top = top(id);
        if (!top.equals(id)) {
            sheets.findLockedById(top);
        }
        Long last = sheets.maxLastFiscalClaimNumber(tree(id), year);
        long number = (last == null ? 0 : last) + 1;
        sheets.saveLastFiscalClaimNumber(id, year, number);
        return number;
    }

    /** The top sheet of a sheet's tree (the sheet itself when it has no parent). */
    private String top(String id) {
        String top = id;
        java.util.Set<String> seen = new java.util.HashSet<>(java.util.List.of(id));
        java.util.Optional<String> first = sheets.findById(id).map(Sheet::getParentId);
        for (String at = first.orElse(null); at != null && seen.add(at); ) {
            java.util.Optional<String> parent = sheets.findById(at).map(Sheet::getParentId);
            if (parent.isEmpty()) {
                break;
            }
            top = at;
            at = parent.get();
        }
        return top;
    }

    private Sheet create(String id, String user) {
        try {
            return sheets.saveAndFlush(new Sheet(id, user, Instant.now(clock), LocalDate.now(clock)));
        } catch (DataIntegrityViolationException raced) {
            // another user created it at the same moment
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }
}
