package net.officefloor.hq.app.holiday;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A holiday whose date is already on the sheet's list. */
@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicateHolidayException extends RuntimeException {
    public DuplicateHolidayException(String message) {
        super(message);
    }
}
