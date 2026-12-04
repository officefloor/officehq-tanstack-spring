package net.officefloor.hq.app.holiday;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

/** Counting business days: every day but Saturday, Sunday and a holiday. */
public final class BusinessDays {

    private BusinessDays() {
    }

    /** Whether a day is a business day, given the holidays. */
    public static boolean isBusinessDay(LocalDate day, Set<LocalDate> holidays) {
        DayOfWeek dow = day.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !holidays.contains(day);
    }

    /**
     * The terms-th business day after a date, counting forward from the day after it; with terms 0,
     * the date itself.
     */
    public static LocalDate after(LocalDate date, int terms, Set<LocalDate> holidays) {
        LocalDate d = date;
        int left = terms;
        while (left > 0) {
            d = d.plusDays(1);
            if (isBusinessDay(d, holidays)) {
                left--;
            }
        }
        return d;
    }
}
