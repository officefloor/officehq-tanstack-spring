package net.officefloor.hq.app.history;

import java.time.LocalDate;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Works something out from a sheet as it stood at the end of a date, exactly as the as-of view
 * (see {@link AsOfFilter}) shows it: the date standing in for the sheet's today, the sheet's rows as
 * they stood then put in place of its live ones (or the live rows, while the sheet's today has not
 * passed the date) within a transaction that is always rolled back. Nothing is stored or audited.
 *
 * <p>Must be called outside any transaction of the caller's (it puts the sheet's rows in place in a
 * transaction of its own).
 */
@Component
public class AsOfRunner {

    private final HistoryService history;
    private final SheetTables tables;
    private final SheetRepository sheets;
    private final TransactionTemplate tx;
    /** One as-of read of a sheet at a time: each puts the same rows in place. */
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public AsOfRunner(HistoryService history, SheetTables tables, SheetRepository sheets,
            PlatformTransactionManager transactions) {
        this.history = history;
        this.tables = tables;
        this.sheets = sheets;
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * The work's result from the sheet's current rows with its today moved to the preview date, within
     * a transaction that is always rolled back: nothing a change of today does happens, nothing is
     * stored or audited. Not an as-of view (no {@link AsOfContext}). None when the sheet does not exist.
     */
    public <T> Optional<T> preview(String sheetId, LocalDate date, Supplier<T> work) {
        if (sheets.findById(sheetId).isEmpty()) {
            return Optional.empty();
        }
        ReentrantLock lock = locks.computeIfAbsent(sheetId, k -> new ReentrantLock());
        lock.lock();
        try {
            return Optional.ofNullable(tx.execute(status -> {
                status.setRollbackOnly();
                tables.moveToday(sheetId, date);
                return work.get();
            }));
        } finally {
            lock.unlock();
        }
    }

    /**
     * The work's result from the sheet as it stood at the end of the date; none when the sheet does
     * not exist (the work is not run).
     */
    public <T> Optional<T> run(String sheetId, LocalDate asOf, Supplier<T> work) {
        Optional<LocalDate> today = sheets.findById(sheetId).map(s -> s.getToday());
        if (today.isEmpty()) {
            return Optional.empty();
        }
        // today not past the date: the sheet as it stands; else its rows as they stood then (none: empty)
        boolean live = !today.get().isAfter(asOf);
        String dumped = live ? null : history.tablesAsOf(sheetId, asOf).orElse(null);
        ReentrantLock lock = locks.computeIfAbsent(sheetId, k -> new ReentrantLock());
        lock.lock();
        AsOfContext.set(asOf);
        try {
            return Optional.ofNullable(tx.execute(status -> {
                status.setRollbackOnly();
                if (live) {
                    tables.moveToday(sheetId, asOf);
                } else {
                    tables.restore(sheetId, dumped, asOf);
                }
                return work.get();
            }));
        } finally {
            AsOfContext.clear();
            lock.unlock();
        }
    }
}
