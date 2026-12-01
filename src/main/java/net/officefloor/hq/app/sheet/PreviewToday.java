package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import java.util.function.Supplier;

/**
 * The preview date a read is answered on (see {@link net.officefloor.hq.app.history.PreviewFilter}): while
 * one is in force on the current thread for a sheet, that sheet's today reads as the date. Nothing is
 * stored: the sheet's real today is untouched, and none of what a change of today does happens.
 */
public final class PreviewToday {

    private record InForce(String sheetId, LocalDate date) {
    }

    private static final ThreadLocal<InForce> IN_FORCE = new ThreadLocal<>();

    private PreviewToday() {
    }

    /** The preview date in force for the sheet on this thread; null when none. */
    public static LocalDate of(String sheetId) {
        InForce p = IN_FORCE.get();
        return p != null && p.sheetId().equals(sheetId) ? p.date() : null;
    }

    /** Run `work` with the sheet's today read as `date` (null: as it is); what was in force before is put back. */
    public static <T> T during(String sheetId, LocalDate date, Supplier<T> work) {
        InForce was = IN_FORCE.get();
        if (date == null) {
            IN_FORCE.remove();
        } else {
            IN_FORCE.set(new InForce(sheetId, date));
        }
        try {
            return work.get();
        } finally {
            if (was == null) {
                IN_FORCE.remove();
            } else {
                IN_FORCE.set(was);
            }
        }
    }

    /** Run `work` with no preview in force (a sheet rebuilt as of a date reads that date as its today). */
    public static <T> T suspended(Supplier<T> work) {
        return during(null, null, work);
    }
}
