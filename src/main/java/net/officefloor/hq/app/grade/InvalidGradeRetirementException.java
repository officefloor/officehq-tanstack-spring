package net.officefloor.hq.app.grade;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A grade that cannot be retired: not a grade of A, B or C, or already retired. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidGradeRetirementException extends RuntimeException {

    public InvalidGradeRetirementException(String message) {
        super(message);
    }
}
