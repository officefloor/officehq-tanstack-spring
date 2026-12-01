package net.officefloor.hq.app.plan;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Pausing a plan already paused, or resuming one that is running. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PlanPauseRefusedException extends RuntimeException {

    public PlanPauseRefusedException(String message) {
        super(message);
    }
}
