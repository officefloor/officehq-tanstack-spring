package net.officefloor.hq.app.holiday;

import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A date already on the sheet's list of holidays. */
@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicateHolidayException extends RuntimeException {

    public DuplicateHolidayException(String sheetId, LocalDate date) {
        super(date + " is already a holiday on sheet " + sheetId);
    }
}
