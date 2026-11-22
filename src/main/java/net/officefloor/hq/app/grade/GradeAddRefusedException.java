package net.officefloor.hq.app.grade;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A grade that may not be added: not one to three capital letters, or already a grade of the sheet. */
@ResponseStatus(HttpStatus.CONFLICT)
public class GradeAddRefusedException extends RuntimeException {
    public GradeAddRefusedException(String message) {
        super(message);
    }
}
