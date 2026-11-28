package net.officefloor.hq.app.rates;

import java.math.RoundingMode;
import net.officefloor.hq.app.audit.SheetChange;

/** A grade's rate set on a sheet: the grade, the rate as shown (two decimals) and its
 *  from-date and to-date (each null when it has none). */
public record RateChanged(String event, String sheetId, String user, String grade, String rate, String from, String to) implements SheetChange {

    static RateChanged set(String user, Rate r) {
        return new RateChanged("RATE_SET", r.getSheetId(), user, r.getGrade().name(),
                r.getRate().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                r.getFrom() == null ? null : r.getFrom().toString(),
                r.getTo() == null ? null : r.getTo().toString());
    }

    @Override
    public String fields() {
        return "grade=" + grade + " rate=" + rate + (from == null ? "" : " from=" + from)
                + (to == null ? "" : " to=" + to);
    }
}
