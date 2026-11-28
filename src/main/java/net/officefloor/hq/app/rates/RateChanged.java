package net.officefloor.hq.app.rates;

import java.math.RoundingMode;
import net.officefloor.hq.app.audit.SheetChange;

/** A grade's rate set on a sheet: the grade and the rate as shown (two decimals). */
public record RateChanged(String event, String sheetId, String user, String grade, String rate) implements SheetChange {

    static RateChanged set(String user, Rate r) {
        return new RateChanged("RATE_SET", r.getSheetId(), user, r.getGrade().name(),
                r.getRate().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
    }

    @Override
    public String fields() {
        return "grade=" + grade + " rate=" + rate;
    }
}
