package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Opening a claim refused: its person already has as many OPEN or PENDING claims as the sheet's
 *  maximum of open claims per person allows. */
@ResponseStatus(HttpStatus.CONFLICT)
public class MaxOpenReachedException extends RuntimeException {

    public MaxOpenReachedException(String message) {
        super(message);
    }
}
