package net.officefloor.hq.app.grade;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A grade merge that may not be made: by anyone but a steward, or of a grade into itself. */
@ResponseStatus(HttpStatus.CONFLICT)
public class GradeMergeRefusedException extends RuntimeException {
    public GradeMergeRefusedException(String message) {
        super(message);
    }
}
