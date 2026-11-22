package net.officefloor.hq.app.opening;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pasted opening balance line that does not read as name,period,amount on the sheet. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class OpeningRefusedException extends RuntimeException {
    public OpeningRefusedException(String message) {
        super(message);
    }
}
