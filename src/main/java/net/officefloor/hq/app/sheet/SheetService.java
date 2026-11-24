package net.officefloor.hq.app.sheet;

import java.time.Instant;
import java.time.LocalDate;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final RollupService rollup;
    private final ApplicationEventPublisher events;

    /** Published, inside the change's transaction, once the sheet's new today is saved and before
     *  the rollup lines of the change are written. */
    public record TodayChanged(String sheetId, String user, LocalDate today) {}

    public SheetService(SheetRepository sheets, RollupService rollup, ApplicationEventPublisher events) {
        this.sheets = sheets;
        this.rollup = rollup;
        this.events = events;
    }

    /** The sheet with this id as the store holds it now; a never-loaded id starts an empty sheet. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> create(id, user));
    }

    /**
     * The sheet's today. Every decision that depends on the date, and every default date, must use
     * this — never the real clock.
     */
    @Transactional
    public LocalDate today(String id, String user) {
        return load(id, user).getToday();
    }

    /**
     * Gives out the sheet's next claim number. The sheets of a tree share one sequence: the number
     * is the next after the last number given on any sheet of the sheet's tree (1 for the first).
     * The rows of the tree's sheets stay locked until the caller's transaction ends, so two users
     * opening claims at once, on the same sheet or on sheets of one tree, take different numbers.
     */
    @Transactional
    public long takeClaimNumber(String id, String user) {
        load(id, user);
        sheets.advanceClaimNumber(id);
        long last = sheets.lastClaimNumber(id) - 1;
        for (String other : new java.util.TreeSet<>(tree(id))) {
            sheets.lockById(other);
            last = Math.max(last, sheets.lastClaimNumber(other));
        }
        sheets.setLastClaimNumber(id, last + 1);
        return last + 1;
    }

    /**
     * Gives out the sheet's next claim number in a fiscal year (FYyyyy), {@code <FY>-<n>}. The sheets
     * of a tree share one sequence per fiscal year, from 1: the number is the next after the last
     * given in that fiscal year on any sheet of the tree. The rows of the tree's sheets stay locked
     * until the caller's transaction ends, so numbers taken at once do not clash.
     */
    @Transactional
    public String takeFiscalClaimNumber(String id, String user, String fiscalYear) {
        load(id, user);
        sheets.lockById(id);
        long last = sheets.lastFiscalNumber(id, fiscalYear);
        for (String other : new java.util.TreeSet<>(tree(id))) {
            sheets.lockById(other);
            last = Math.max(last, sheets.lastFiscalNumber(other, fiscalYear));
        }
        sheets.setLastFiscalNumber(id, fiscalYear, last + 1);
        return fiscalYear + "-" + (last + 1);
    }

    /** The sheet, its row held locked until the caller's transaction ends, so changes that check
     *  the sheet's data before writing (such as overlapping periods) run one at a time. */
    @Transactional
    public Sheet lock(String id, String user) {
        load(id, user);
        return sheets.lockById(id).orElseThrow();
    }

    /** Change the sheet's today. */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        if (!today.equals(sheet.getToday())) {
            // Each person's due-total as it stood on the day being left, before anything else.
            rollup.recordSnapshot(id, user, before);
        }
        sheet.setToday(today);
        Sheet saved = sheets.saveAndFlush(sheet);
        // What follows the new today (such as periods past their grace days closing) happens now.
        events.publishEvent(new TodayChanged(id, user, today));
        // No line of its own: only the figures the new today moves.
        rollup.recordMoves(id, user, before);
        return saved;
    }

    /** Whether the sheet is archived (a never-loaded id is not). */
    @Transactional(readOnly = true)
    public boolean isArchived(String id) {
        return sheets.findById(id).map(Sheet::isArchived).orElse(false);
    }

    /** Whether a sheet with this id has been loaded (is held in the store). */
    @Transactional(readOnly = true)
    public boolean exists(String id) {
        return sheets.existsById(id);
    }

    /** The sheet's descendants: its children (the sheets naming it as their parent), their
     *  children, and so on, each once, as the store holds them now; the sheet itself is left out. */
    @Transactional(readOnly = true)
    public java.util.List<Sheet> descendants(String id) {
        java.util.List<Sheet> found = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>(java.util.List.of(id));
        java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>(java.util.List.of(id));
        while (!queue.isEmpty()) {
            for (String child : sheets.childIds(queue.poll())) {
                if (seen.add(child)) {
                    sheets.findById(child).ifPresent(found::add);
                    queue.add(child);
                }
            }
        }
        return found;
    }

    /** The other sheets of the sheet's tree, as the store holds them now: its ancestors (its parent,
     *  their parent, and so on) and its descendants; the sheet itself is left out. */
    @Transactional(readOnly = true)
    public java.util.Set<String> tree(String id) {
        java.util.Set<String> found = new java.util.LinkedHashSet<>();
        java.util.Set<String> seen = new java.util.HashSet<>(java.util.List.of(id));
        String at = id;
        while (true) {
            String parent = sheets.findById(at).map(Sheet::getParent).orElse(null);
            if (parent == null || !seen.add(parent)) {
                break;
            }
            if (sheets.existsById(parent)) {
                found.add(parent);
            }
            at = parent;
        }
        descendants(id).forEach(s -> found.add(s.getId()));
        found.remove(id);
        return found;
    }

    /** The other sheets of the sheet's tree (see {@link #tree}), as the store holds them now, by id. */
    @Transactional(readOnly = true)
    public java.util.List<Sheet> treeSheets(String id) {
        return tree(id).stream().sorted().map(sheets::findById)
                .flatMap(java.util.Optional::stream).toList();
    }

    private Sheet create(String id, String user) {
        try {
            // The only place the real clock is read: a new sheet's today starts as the real date.
            return sheets.saveAndFlush(new Sheet(id, user, Instant.now(), LocalDate.now()));
        } catch (DataIntegrityViolationException raced) {
            // Another user loaded the same new id at the same moment.
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }
}
