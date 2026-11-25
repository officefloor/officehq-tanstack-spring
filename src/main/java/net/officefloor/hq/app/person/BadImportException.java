package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An imported line that cannot be read as name,grade,terms,contact, or breaks the person form's rules. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
public class BadImportException extends RuntimeException {
    public BadImportException(String message) {
        super(message);
    }
}
