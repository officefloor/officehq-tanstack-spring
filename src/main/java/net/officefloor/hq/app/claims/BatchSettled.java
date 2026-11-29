package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.math.RoundingMode;
import net.officefloor.hq.app.audit.SheetChange;

/** A bulk settle that went through: its batch number, how many claims it settled (PENDING counts), and the frozen
 *  figures of those it left SETTLED, added up. Written after the claims' own lines. */
public record BatchSettled(String sheetId, String user, int batch, int count, BigDecimal total) implements SheetChange {

    @Override
    public String event() {
        return "BATCH_SETTLED";
    }

    @Override
    public String fields() {
        return "batch=" + batch + " count=" + count + " total=" + total.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
