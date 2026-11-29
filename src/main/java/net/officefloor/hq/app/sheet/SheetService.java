package net.officefloor.hq.app.sheet;

import java.time.Instant;
import java.time.LocalDate;
import net.officefloor.hq.app.rollup.Rollup;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final Rollup rollup;
    private final org.springframework.context.ApplicationEventPublisher events;

    public SheetService(SheetRepository sheets, Rollup rollup, org.springframework.context.ApplicationEventPublisher events) {
        this.sheets = sheets;
        this.rollup = rollup;
        this.events = events;
    }

    /** The sheet with this id, started empty (today = the real date) the first time it is loaded. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> {
            try {
                return sheets.saveAndFlush(new Sheet(id, user, Instant.now(), LocalDate.now()));
            } catch (DataIntegrityViolationException raced) {
                // another user started the same sheet at the same moment
                return sheets.findById(id).orElseThrow(() -> raced);
            }
        });
    }

    /** Whether a sheet with this id has been loaded. */
    @Transactional(readOnly = true)
    public boolean exists(String id) {
        return sheets.existsById(id);
    }

    /**
     * The sheet's today. Every date-dependent decision and default date in the app takes its date
     * from here, never from the real clock.
     */
    @Transactional(readOnly = true)
    public LocalDate today(String id) {
        return sheets.findById(id).map(Sheet::getToday).orElseGet(LocalDate::now);
    }

    /** Change the sheet's today; each person's due-total on the day being left is
     *  audited first (SNAPSHOT), and the figures it moves are audited. What the new
     *  today brings with it (periods closed past their grace days) is done, and audited, before those figures. */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        Sheet sheet = load(id, user);
        Rollup.Snapshot before = rollup.snapshot(id);
        if (!today.equals(sheet.getToday())) {
            // the day's record (for the as-of views) is taken before its snapshots are written as the today leaves it
            events.publishEvent(new TodayChanging(id, sheet.getToday()));
            rollup.auditScores(id, user, before);
            rollup.auditSnapshot(id, user, sheet.getToday(), before);
        }
        LocalDate from = sheet.getToday();
        sheet.setToday(today);
        Sheet saved = sheets.saveAndFlush(sheet);
        events.publishEvent(new TodayChanged(id, user, from));
        rollup.audit(id, user, before);
        return saved;
    }

    /** Lock the sheet row until the caller's transaction ends: changes that check the whole sheet are serialised. */
    @Transactional
    public void lock(String id) {
        sheets.lockById(id);
    }

    /**
     * Give out the sheet's next claim number: 1 for the first, then 2, and so on. The increment
     * holds the sheet row's lock until the caller's transaction commits, so concurrent callers are
     * serialised and no number is given twice or skipped.
     */
    @Transactional
    public int nextClaimNumber(String id) {
        if (sheets.incrementClaimNumber(id) != 1) throw new IllegalStateException("no sheet " + id);
        return sheets.lastClaimNumber(id);
    }

    /**
     * Give out the next number of the sheet-wide sequence the sheets of a tree share: one after the last number given
     * on the sheet or any of the {@code others} (the other sheets of its tree). Every sheet of the tree is locked, in id
     * order, until the caller's transaction commits, so no number is given twice.
     */
    @Transactional
    public int nextClaimNumber(String id, java.util.Collection<String> others) {
        if (others.isEmpty()) return nextClaimNumber(id);
        java.util.TreeSet<String> tree = new java.util.TreeSet<>(others);
        tree.add(id);
        int last = 0;
        for (String sheet : tree) {
            if (sheets.lockById(sheet) == null) {
                if (sheet.equals(id)) throw new IllegalStateException("no sheet " + id);
                continue;
            }
            last = Math.max(last, sheets.lastClaimNumber(sheet));
        }
        int n = last + 1;
        sheets.setLastClaimNumber(id, n);
        return n;
    }

    /**
     * Give out the next number of fiscal year {@code fy}'s sequence the sheets of a tree share: one after the last
     * number given within that fiscal year on the sheet or any of the {@code others} (the other sheets of its tree),
     * so the first is 1. Every sheet of the tree is locked, in id order, until the caller's transaction commits.
     */
    @Transactional
    public int nextFiscalClaimNumber(String id, java.util.Collection<String> others, int fy) {
        java.util.TreeSet<String> tree = new java.util.TreeSet<>(others);
        tree.add(id);
        int last = 0;
        for (String sheet : tree) {
            if (sheets.lockById(sheet) == null) {
                if (sheet.equals(id)) throw new IllegalStateException("no sheet " + id);
                continue;
            }
            Integer given = sheets.lastFiscalClaimNumber(sheet, fy);
            if (given != null) last = Math.max(last, given);
        }
        int n = last + 1;
        sheets.setLastFiscalClaimNumber(id, fy, n);
        return n;
    }

    /** Give out the sheet's next bulk settle batch number: 1 for the first, then 2, and so on (held, like the claim
     *  number, by the sheet row's lock until the caller's transaction commits). */
    @Transactional
    public int nextSettleBatch(String id) {
        if (sheets.incrementSettleBatch(id) != 1) throw new IllegalStateException("no sheet " + id);
        return sheets.lastSettleBatch(id);
    }
}
