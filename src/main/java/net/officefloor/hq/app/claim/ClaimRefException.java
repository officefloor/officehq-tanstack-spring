package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The claim's external reference is already used on the sheet (compared without regard to case). */
@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
public class ClaimRefException extends RuntimeException {
    public ClaimRefException(String ref) {
        super("The reference " + ref + " is already used on this sheet");
    }
}
