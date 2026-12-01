package net.officefloor.hq.app.history;

import java.time.LocalDate;
import java.util.function.Supplier;
import net.officefloor.hq.app.sheet.PreviewToday;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * A sheet's current records seen as if its today were another date (a user's preview): the work reads the
 * sheet's today as the date (see {@link PreviewToday}; nothing is stored, so none of what a change of the
 * sheet's today does happens — no snapshots, scores or auto-closing), in a transaction of its own that is
 * then rolled back, so nothing the work might write on that date is ever kept.
 */
@Service
public class SheetPreview {

    /** Run `work` over the sheet with `date` as its today, then throw that away; what `work` returns is kept. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public <T> T on(String sheetId, LocalDate date, Supplier<T> work) {
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        return PreviewToday.during(sheetId, date, work);
    }
}
