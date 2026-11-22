package net.officefloor.hq.app.rollover;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A year end rollover refused: by anyone but a steward, or of a year with no periods. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class RolloverRefusedException extends RuntimeException {
    public RolloverRefusedException(String message) {
        super(message);
    }
}
