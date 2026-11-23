package net.officefloor.hq.app.rate;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A rate withdrawal asked for by someone other than a steward. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class RateWithdrawRefusedException extends RuntimeException {

    public RateWithdrawRefusedException(String message) {
        super(message);
    }
}
