package net.officefloor.hq.app.importing;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An imported line that does not read as name,grade,terms,contact under the person form's rules. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class ImportRefusedException extends RuntimeException {
    public ImportRefusedException(String message) {
        super(message);
    }
}
