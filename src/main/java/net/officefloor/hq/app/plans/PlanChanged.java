package net.officefloor.hq.app.plans;

import java.math.RoundingMode;
import net.officefloor.hq.app.audit.SheetChange;

/** A plan added to a person on a sheet. */
public record PlanChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static PlanChanged added(String user, String name, Plan p) {
        return new PlanChanged("PLAN_ADDED", p.getSheetId(), user,
                "name=" + name + " amount=" + p.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString()
                        + " start=" + p.getStartDate()
                        + (p.getDayOfMonth() != null ? " day=" + p.getDayOfMonth() : " every=" + p.getEveryDays())
                        + " end=" + p.getEndDate());
    }
}
