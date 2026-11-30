package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Opening a claim refused: its person already has as many OPEN or PENDING claims in its period as the
 *  period's cap allows. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PeriodCapReachedException extends RuntimeException {

    public PeriodCapReachedException(String message) {
        super(message);
    }
}
