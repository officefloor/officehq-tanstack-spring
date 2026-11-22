package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The claim cannot be opened: its person already has as many OPEN or PENDING claims in its period as the period's cap. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimCapException extends RuntimeException {
    public ClaimCapException(String period, int cap) {
        super("The person already has " + cap + " open claims in period " + period + ", its cap");
    }
}
