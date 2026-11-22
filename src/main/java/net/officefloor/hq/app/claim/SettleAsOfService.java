package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.concurrent.locks.ReentrantLock;
import net.officefloor.hq.app.asof.SnapshotService;
import net.officefloor.hq.app.due.DueService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Works out a claim's due as it stood at the end of a date, as the as-of view shows it: the sheet
 * as kept at the end of the date, with the date as its today. Called outside any transaction; the
 * view is laid out in a transaction of its own that is rolled back.
 */
@Service
public class SettleAsOfService {

    /** The claim's due as of the date (null when unknown). */
    public record Figure(BigDecimal due) {
    }

    private final SnapshotService snapshots;
    private final ClaimRepository claims;
    private final DueService dues;
    private final TransactionTemplate tx;

    public SettleAsOfService(SnapshotService snapshots, ClaimRepository claims, DueService dues,
            PlatformTransactionManager transactions) {
        this.snapshots = snapshots;
        this.claims = claims;
        this.dues = dues;
        this.tx = new TransactionTemplate(transactions);
    }

    /**
     * The claim's due at the end of the date; refused for a date after the sheet's today, or a claim
     * that did not exist then.
     */
    public Figure dueAsOf(String sheet, Long personId, Long id, LocalDate on) {
        LocalDate today = snapshots.today(sheet);
        if (today == null || on.isAfter(today)) {
            throw new ClaimSettleDateException("A claim cannot be settled as of " + on + ", after the sheet's today");
        }
        ReentrantLock viewing = snapshots.viewing();
        viewing.lock();
        try {
            Figure figure = tx.execute(status -> {
                status.setRollbackOnly();
                try {
                    snapshots.enter(sheet, on);
                    if (claims.findByIdAndSheetIdAndPersonId(id, sheet, personId).isEmpty()) {
                        return null;
                    }
                    return new Figure(dues.dues(sheet).claims().get(id));
                } finally {
                    snapshots.leave();
                }
            });
            if (figure == null) {
                throw new ClaimSettleDateException("Claim " + id + " did not exist on " + on);
            }
            return figure;
        } finally {
            viewing.unlock();
        }
    }
}
