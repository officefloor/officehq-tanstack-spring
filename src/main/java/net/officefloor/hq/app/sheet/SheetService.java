package net.officefloor.hq.app.sheet;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.claims.Rollup;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Loads sheets: a sheet id never used before starts an empty sheet. Also keeps each sheet's
 * today — the date every feature uses for date decisions and default dates, never the real clock
 * (ask {@link #today(String)}).
 */
@Service
public class SheetService {

    private final SheetRepository sheets;
    private final Rollup rollup;
    private final SheetParents tree;

    private final ObjectProvider<TodayListener> listeners;

    public SheetService(SheetRepository sheets, Rollup rollup, ObjectProvider<TodayListener> listeners,
            SheetParents tree) {
        this.listeners = listeners;
        this.tree = tree;
        this.sheets = sheets;
        this.rollup = rollup;
    }

    /** The sheet with this id, made (empty, today = the real date) when never loaded before. */
    public Sheet load(String id) {
        try {
            return sheets.findById(id).orElseGet(() -> sheets.saveAndFlush(new Sheet(id, Instant.now(), LocalDate.now())));
        } catch (DataIntegrityViolationException raced) {
            // another user made it at the same moment: it exists now
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }

    /** Whether a sheet with this id has ever been loaded (looking does not make it). */
    @Transactional(readOnly = true)
    public boolean exists(String id) {
        return sheets.existsById(id);
    }

    /** Whether the sheet is archived (a sheet never loaded is not). */
    @Transactional(readOnly = true)
    public boolean isArchived(String id) {
        return sheets.findById(id).map(Sheet::isArchived).orElse(false);
    }

    /** Archives the sheet (locked while it is); one already archived is refused (423). */
    @Transactional
    public Sheet archive(String id) {
        Sheet sheet = lock(id);
        if (sheet.isArchived()) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "the sheet is already archived");
        }
        sheet.archive();
        return sheets.saveAndFlush(sheet);
    }

    /** The sheet's today: the date every date decision and default date on it uses. */
    public LocalDate today(String id) {
        return load(id).getToday();
    }

    /** Loads the sheet and locks it until the caller's transaction ends, so changes to it are made one at a time. */
    @Transactional
    public Sheet lock(String id) {
        load(id);
        return sheets.lockById(id).orElseThrow();
    }

    /**
     * Takes the next claim number of the sheet's tree (the sheet, its ancestors and descendants
     * share one sequence): one more than the last number given on any sheet of the tree. Every
     * sheet of the tree is locked (in id order) until the caller's transaction ends, so two claims
     * opened at once anywhere in the tree never share a number.
     */
    @Transactional
    public long takeClaimNumber(String id) {
        load(id);
        java.util.TreeSet<String> ids = new java.util.TreeSet<>(tree.treeOf(id));
        ids.add(id);
        Sheet sheet = null;
        long last = 0;
        for (String each : ids) {
            Sheet locked = sheets.lockById(each).orElse(null);
            if (locked == null) {
                continue;
            }
            last = Math.max(last, locked.getLastClaimNumber());
            if (each.equals(id)) {
                sheet = locked;
            }
        }
        long number = last + 1;
        sheet.setLastClaimNumber(number);
        sheets.saveAndFlush(sheet);
        return number;
    }

    /**
     * Locks every sheet of the sheet's tree (the sheet, its ancestors and descendants), in id order,
     * until the caller's transaction ends, and returns their ids (the sheet's own included), so a
     * number shared across the tree is taken by one claim at a time.
     */
    @Transactional
    public List<String> lockTree(String id) {
        load(id);
        java.util.TreeSet<String> ids = new java.util.TreeSet<>(tree.treeOf(id));
        ids.add(id);
        List<String> locked = new java.util.ArrayList<>();
        for (String each : ids) {
            if (sheets.lockById(each).isPresent()) {
                locked.add(each);
            }
        }
        return locked;
    }

    /** Takes the sheet's next bulk settle batch number (1, 2, ...), the sheet locked as above. */
    @Transactional
    public long takeSettleBatch(String id) {
        load(id);
        Sheet sheet = sheets.lockById(id).orElseThrow();
        long batch = sheet.takeSettleBatch();
        sheets.saveAndFlush(sheet);
        return batch;
    }

    /**
     * Change the sheet's today; a date that is not a real yyyy-MM-dd date is refused (400). The
     * figures that move with it are recorded (by {@code user}); each person's due-total on the day being left is recorded first (SNAPSHOT lines).
     */
    @Transactional
    public Sheet setToday(String id, String user, String today) {
        LocalDate date;
        try {
            date = LocalDate.parse(today.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + today);
        }
        Sheet sheet = lock(id);
        Rollup.Snapshot before = rollup.snapshot(id);
        // each person's due-total on the day being left, before anything the change sets off
        LocalDate left = sheet.getToday();
        rollup.recordScores(id, user, before);
        rollup.recordSnapshot(id, user, left, before);
        sheet.setToday(date);
        Sheet saved = sheets.saveAndFlush(sheet);
        // what the new today sets off (periods closing past their grace days) comes before the
        // figures that move with it
        listeners.orderedStream().forEach(l -> l.todayChanged(id, user, date, left));
        rollup.recordChanges(id, user, before);
        return saved;
    }
}
