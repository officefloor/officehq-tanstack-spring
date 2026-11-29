package net.officefloor.hq.app.claims;

import java.math.RoundingMode;
import net.officefloor.hq.app.audit.SheetChange;

/** A claim template saved on a sheet: its name, amount and note. */
public record TemplateChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static TemplateChanged saved(String user, ClaimTemplate t) {
        return new TemplateChanged("TEMPLATE_SAVED", t.getSheetId(), user,
                "name=" + t.getName() + " amount=" + t.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString()
                        + " note=" + t.getNote());
    }
}
