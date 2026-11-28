package net.officefloor.hq.app.claims;

import net.officefloor.hq.app.audit.SheetChange;

/** A void reason added to a sheet: its text. */
public record VoidReasonChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static VoidReasonChanged added(String user, VoidReason r) {
        return new VoidReasonChanged("VOID_REASON_ADDED", r.getSheetId(), user, "reason=" + r.getReason());
    }
}
