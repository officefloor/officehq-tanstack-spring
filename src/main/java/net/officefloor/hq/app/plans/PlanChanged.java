package net.officefloor.hq.app.plans;

import java.math.RoundingMode;
import net.officefloor.hq.app.audit.SheetChange;

/** A plan added to a person on a sheet, paused or resumed, or its amount changed. */
public record PlanChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static PlanChanged added(String user, String name, Plan p) {
        return new PlanChanged("PLAN_ADDED", p.getSheetId(), user,
                "name=" + name + " amount=" + p.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString()
                        + " start=" + p.getStartDate()
                        + (p.getDayOfMonth() != null ? " day=" + p.getDayOfMonth() : " every=" + p.getEveryDays())
                        + " end=" + p.getEndDate()
                        + (p.getTargetSheetId() != null ? " sheet=" + p.getTargetSheetId() : ""));
    }

    static PlanChanged amountChanged(String user, String name, Plan p) {
        return new PlanChanged("PLAN_CHANGED", p.getSheetId(), user, "name=" + name + " start=" + p.getStartDate()
                + " amount=" + p.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
    }

    static PlanChanged paused(String user, String name, Plan p) {
        return new PlanChanged("PLAN_PAUSED", p.getSheetId(), user, "name=" + name + " start=" + p.getStartDate());
    }

    static PlanChanged resumed(String user, String name, Plan p) {
        return new PlanChanged("PLAN_RESUMED", p.getSheetId(), user, "name=" + name + " start=" + p.getStartDate());
    }
}
