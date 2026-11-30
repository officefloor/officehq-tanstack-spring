package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An imported line that is not name,grade,terms,contact as the person form takes them, or repeats a
 *  name or contact given earlier in the same import. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidImportException extends RuntimeException {
    public InvalidImportException(String message) {
        super(message);
    }
}
