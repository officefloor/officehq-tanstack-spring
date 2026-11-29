package net.officefloor.hq.app.pools;

import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.audit.SheetChange;

/** A pool added to a sheet, or a member added to a pool. */
public record PoolChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static PoolChanged added(String user, Pool p) {
        return new PoolChanged("POOL_ADDED", p.getSheetId(), user, "name=" + p.getName());
    }

    static PoolChanged memberAdded(String user, Pool p, String person, BigDecimal share, LocalDate from, LocalDate to) {
        return new PoolChanged("POOL_MEMBER_ADDED", p.getSheetId(), user,
                "pool=" + p.getName() + " name=" + person + " share=" + share.toPlainString()
                        + (from == null ? "" : " from=" + from) + (to == null ? "" : " to=" + to));
    }
}
