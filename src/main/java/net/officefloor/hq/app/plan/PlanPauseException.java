package net.officefloor.hq.app.plan;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pause or resume refused: the plan is already paused, or not paused. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PlanPauseException extends RuntimeException {
    public PlanPauseException(String message) {
        super(message);
    }
}
