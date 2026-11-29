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

    /** The newest version of a grade's rate for a from-date withdrawn: RATE_WITHDRAWN grade=<grade> from=<date when one>. */
    static RateChanged withdrawn(String user, Rate r) {
        return new RateChanged("RATE_WITHDRAWN", r.getSheetId(), user, r.getGrade().name(), null,
                r.getFrom() == null ? null : r.getFrom().toString(), null);
    }

    @Override
    public String fields() {
        if ("RATE_WITHDRAWN".equals(event)) return "grade=" + grade + (from == null ? "" : " from=" + from);
        return "grade=" + grade + " rate=" + rate + (from == null ? "" : " from=" + from)
                + (to == null ? "" : " to=" + to);
    }
}
