package net.officefloor.hq.app.grade;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A retired grade chosen for a new person or in an edit, or a grade retired a second time. */
@ResponseStatus(HttpStatus.CONFLICT)
public class RetiredGradeException extends RuntimeException {
    public RetiredGradeException(String message) {
        super(message);
    }
}
