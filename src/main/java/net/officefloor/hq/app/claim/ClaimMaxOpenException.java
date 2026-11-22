package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The claim cannot be opened: its person already has as many OPEN or PENDING claims as the sheet's maximum. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimMaxOpenException extends RuntimeException {
    public ClaimMaxOpenException(int max) {
        super("The person already has " + max + " open claims, the sheet's maximum");
    }
}
