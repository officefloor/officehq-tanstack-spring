package net.officefloor.hq.app.holiday;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

/** Business-day arithmetic: every day but a Saturday, a Sunday or one of the given holidays. */
public final class BusinessDays {

    private BusinessDays() {
    }

    /** Whether a date is a business day, given the holidays. */
    public static boolean isBusinessDay(LocalDate date, Set<LocalDate> holidays) {
        DayOfWeek d = date.getDayOfWeek();
        return d != DayOfWeek.SATURDAY && d != DayOfWeek.SUNDAY && !holidays.contains(date);
    }

    /** The terms-th business day after a date, counting from the day after it (terms of 0: the date itself). */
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
