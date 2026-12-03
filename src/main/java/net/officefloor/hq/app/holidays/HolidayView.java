package net.officefloor.hq.app.holidays;

/** A holiday as the screen sees it: its date as yyyy-MM-dd. */
public record HolidayView(String date) {

    static HolidayView of(Holiday holiday) {
        return new HolidayView(holiday.getDay().toString());
    }
}
