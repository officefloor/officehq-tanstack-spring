package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim's external reference already used by another claim on the sheet (compared without regard to case). */
@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicateRefException extends RuntimeException {
    public DuplicateRefException(String ref) {
        super("The reference " + ref + " is already used on the sheet");
    }
}
