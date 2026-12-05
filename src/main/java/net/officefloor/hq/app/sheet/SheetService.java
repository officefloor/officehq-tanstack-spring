package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.snapshot.PersonSnapshot;
import net.officefloor.hq.app.snapshot.PersonSnapshotRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Loads sheets by id; a sheet never loaded before starts empty. Owns each sheet's "today". */
@Service
public class SheetService {

    private final SheetRepository sheets;
    private final RollupService rollup;
    private final Audit audit;
    private final SheetCreator creator;
    private final PersonSnapshotRepository snapshots;

    public SheetService(SheetRepository sheets, RollupService rollup, Audit audit, SheetCreator creator,
            PersonSnapshotRepository snapshots) {
        this.creator = creator;
        this.snapshots = snapshots;
        this.sheets = sheets;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** The sheet with this id, created (empty) the first time the id is loaded. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> create(id, user));
    }

    /**
     * The sheet's descendants: the sheets naming it as their parent (its children), their children,
     * and so on, each once, breadth first and sorted by id within a level. The sheet itself is never
     * one; nothing is created.
     */
    @Transactional(readOnly = true)
    public List<String> descendants(String id) {
        Set<String> seen = new LinkedHashSet<>();
        seen.add(id);
        List<String> level = List.of(id);
        while (!level.isEmpty()) {
            List<String> next = new ArrayList<>();
            for (String at : level) {
                for (String child : sheets.namingAsParent(at)) {
                    boolean isChild = sheets.findById(child).map(Sheet::getParent).filter(at::equals).isPresent();
                    if (isChild && seen.add(child)) {
                        next.add(child);
                    }
                }
            }
            next.sort(null);
            level = next;
        }
        seen.remove(id);
        return new ArrayList<>(seen);
    }

    /**
     * The other sheets of the sheet's tree, among the sheets that exist: its ancestors, and the
     * descendants of its topmost ancestor (so its own descendants too). The sheet itself is never one.
     */
    @Transactional(readOnly = true)
    public Set<String> treeOthers(String id) {
        Set<String> ancestors = new LinkedHashSet<>();
        ancestors.add(id);
        String root = id;
        String at = sheets.findById(id).map(Sheet::getParent).orElse(null);
        while (at != null && !at.isBlank() && sheets.existsById(at) && ancestors.add(at)) {
            root = at;
            at = sheets.findById(at).map(Sheet::getParent).orElse(null);
        }
        Set<String> tree = new LinkedHashSet<>(ancestors);
        tree.add(root);
        tree.addAll(descendants(root));
        tree.remove(id);
        return tree;
    }

    /**
     * The sheet's today. Every date decision and every default date on a sheet must come from
     * here, never from the real clock.
     */
    @Transactional
    public LocalDate today(String id, String user) {
        return load(id, user).getToday();
    }

    /** The date a new claim takes when none is given: the sheet's entry date while set, else its today. */
    @Transactional
    public LocalDate entryDate(String id, String user) {
        Sheet sheet = load(id, user);
        LocalDate entry = sheet.getEntryDate();
        return entry == null ? sheet.getToday() : entry;
    }

    /**
     * Change the sheet's today; {@code then} runs once the new today is set, before how the sheet's
     * figures moved is audited. When the today actually changes and the score log is on, one SCORE
     * line per person (in list order) first records their score on the day being left; then one SNAPSHOT line per person (in
     * list order) first records their due-total as it stood on the day being left, and the same
     * is stored as the person's snapshot line. The lines are stored once the new today is in place,
     * so the as-of view of the day being left (as it stood at its end) has not got them yet.
     */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today, Runnable then) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        java.util.List<PersonSnapshot> lines = new java.util.ArrayList<>();
        if (!today.equals(sheet.getToday())) {
            LocalDate leaving = sheet.getToday();
            if (sheet.isScoreLog()) {
                rollup.scores(id).values().forEach(
                        sc -> audit.change("SCORE", id, user, "name=" + sc.name(), "score=" + sc.score()));
            }
            before.people().forEach((personId, f) -> {
                audit.change("SNAPSHOT", id, user, "name=" + f.name(), "due-total=" + f.dueTotal());
                lines.add(new PersonSnapshot(id, personId, leaving, f.dueTotal()));
            });
        }
        sheet.setToday(today);
        Sheet saved = sheets.saveAndFlush(sheet);
        if (!lines.isEmpty()) {
            snapshots.saveAllAndFlush(lines);
        }
        then.run();
        rollup.audit(id, user, before);
        return saved;
    }

    /** Change the sheet's policy date (null: the sheet's today), auditing how the sheet's figures moved after {@code then} runs. */
    @Transactional
    public Sheet setPolicyDate(String id, String user, LocalDate policyDate, Runnable then) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setPolicyDate(policyDate);
        Sheet saved = sheets.saveAndFlush(sheet);
        then.run();
        rollup.audit(id, user, before);
        return saved;
    }

    /** How a live figure rounds by this date (a claim's, or the corrected claim's): see {@link Sheet#roundingFor}. */
    @Transactional(readOnly = true)
    public RoundingMode rounding(String id, LocalDate roundDate) {
        return sheets.findById(id).map(s -> s.roundingFor(roundDate)).orElse(RoundingMode.HALF_EVEN);
    }

    /** A claim's figure (null: n/a) with its late charge on top, as of the sheet's today. */
    @Transactional
    public BigDecimal withLateCharge(String id, String user, BigDecimal figure, boolean open, LocalDate claimDate,
            LocalDate dueBy, String grade) {
        return load(id, user).withLateCharge(figure, open, claimDate, dueBy, grade);
    }

    /**
     * Record a dated setting's value (null: none) from a date (see {@link Sheet#record}). When
     * {@code moves} is true, how the sheet's figures moved is audited after {@code then} runs;
     * otherwise {@code then} just runs.
     */
    @Transactional
    public Sheet record(String id, String user, String key, LocalDate from, String value, boolean moves,
            Runnable then) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = moves ? rollup.snapshot(id) : null;
        sheet.record(key, from, value);
        Sheet saved = sheets.saveAndFlush(sheet);
        then.run();
        if (moves) {
            rollup.audit(id, user, before);
        }
        return saved;
    }

    /** A live due of a claim dated {@code date} raised to the floor in force then (the starting floor for a sheet not yet stored). */
    @Transactional(readOnly = true)
    public BigDecimal floored(String id, BigDecimal due, LocalDate date) {
        return sheets.findById(id).map(s -> s.floored(due, date))
                .orElseGet(() -> due == null || due.compareTo(Sheet.DEFAULT_FLOOR) >= 0 ? due : Sheet.DEFAULT_FLOOR);
    }

    /**
     * Lock every sheet of the sheet's tree (in id order, so two sheets of the tree numbering at once
     * never deadlock) until the transaction ends; returns the tree's sheet ids.
     */
    @Transactional
    public Set<String> lockTree(String id) {
        java.util.TreeSet<String> tree = new java.util.TreeSet<>(treeOthers(id));
        tree.add(id);
        for (String at : tree) {
            sheets.lockById(at);
        }
        return tree;
    }

    /** Change the sheet's period numbering from-date (null: off). */
    @Transactional
    public Sheet setPeriodNumberingFrom(String id, String user, LocalDate from) {
        Sheet sheet = load(id, user);
        sheet.setPeriodNumberingFrom(from);
        return sheets.saveAndFlush(sheet);
    }

    /** Whether the sheet is archived (a sheet not yet stored is not). */
    @Transactional(readOnly = true)
    public boolean isArchived(String id) {
        return sheets.findById(id).map(Sheet::isArchived).orElse(false);
    }

    /** Archive the sheet: from now on every change to it is refused (409 when it already is). */
    @Transactional
    public Sheet archive(String id, String user) {
        Sheet sheet = load(id, user);
        if (sheet.isArchived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The sheet is archived");
        }
        sheet.setArchived(true);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SHEET_ARCHIVED", id, user);
        return saved;
    }

    /** Start a new settle batch on the sheet: its number (1, 2, ...), the sheet's row locked until the transaction ends. */
    @Transactional
    public int nextSettleBatch(String id) {
        sheets.advanceSettleBatch(id);
        return sheets.lastSettleBatch(id);
    }

    /** Lock the sheet's row until the transaction ends. */
    @Transactional
    public void lock(String id) {
        sheets.lockById(id);
    }

    private Sheet create(String id, String user) {
        try {
            creator.create(id, user);
        } catch (DataIntegrityViolationException raced) {
            // Another user loaded the same new id at the same moment: theirs is the sheet.
        }
        return sheets.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "The sheet could not be created"));
    }
}
