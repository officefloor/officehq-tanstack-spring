package net.officefloor.hq.app.holiday;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A holiday that may not be added: its date is already on the sheet's list. */
@ResponseStatus(HttpStatus.CONFLICT)
public class HolidayRefusedException extends RuntimeException {
    public HolidayRefusedException(String message) {
        super(message);
    }
}
