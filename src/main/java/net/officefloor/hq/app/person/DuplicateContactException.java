package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A contact another person on the sheet already has (compared trimmed and lower-cased). */
@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicateContactException extends RuntimeException {
    public DuplicateContactException(String sheetId, String contact) {
        super("The contact '" + contact + "' is already in use on sheet " + sheetId);
    }
}
