package net.officefloor.hq.app.asof;

import java.time.LocalDate;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import net.officefloor.hq.app.rate.RateChain;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Works something out on a sheet as it stood at the end of a date: inside a transaction that first
 * rebuilds the sheet (and the sheets it takes its rates from) as of the date, and is always rolled
 * back, so it writes nothing to the store. Work on one sheet as of a date runs one at a time.
 */
@Service
public class AsOfView {

    private final SheetHistory history;
    private final RateChain rateChain;
    private final TransactionTemplate rolledBack;
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public AsOfView(SheetHistory history, RateChain rateChain, PlatformTransactionManager transactions) {
        this.history = history;
        this.rateChain = rateChain;
        this.rolledBack = new TransactionTemplate(transactions);
    }

    /**
     * The work's answer on the sheet's current records as if its today were the preview date: inside
     * a transaction that only sets the sheet's today (none of what a change of today does happens)
     * and is always rolled back, so nothing is written to the store or the audit file.
     */
    public <T> T preview(String sheetId, LocalDate date, Supplier<T> work) {
        ReentrantLock lock = locks.computeIfAbsent(sheetId, k -> new ReentrantLock());
        lock.lock();
        try {
            return rolledBack.execute(status -> {
                status.setRollbackOnly();
                history.previewToday(sheetId, date);
                return work.get();
            });
        } finally {
            lock.unlock();
        }
    }

    /** The work's answer on the sheet as of the date; nothing it (or the rebuild) writes is kept. */
    public <T> T as(String sheetId, LocalDate asOf, Supplier<T> work) {
        ReentrantLock lock = locks.computeIfAbsent(sheetId, k -> new ReentrantLock());
        lock.lock();
        try {
            return rolledBack.execute(status -> {
                status.setRollbackOnly();
                history.rebuild(sheetId, asOf);
                // The rates the sheet takes from its parents are theirs as of the same date, by the parent's
                // own today: as first loaded when no change was made by then. A parent with no history kept
                // gives them as they stand.
                for (String ancestor : rateChain.rateSheets(sheetId)) {
                    if (history.isKept(ancestor)) {
                        history.rebuild(ancestor, asOf);
                    }
                }
                return work.get();
            });
        } finally {
            lock.unlock();
        }
    }
}
