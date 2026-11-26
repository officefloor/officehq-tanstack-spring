package net.officefloor.hq.app.grade;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A grade added that is already one of the sheet's grades. */
@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicateGradeException extends RuntimeException {
    public DuplicateGradeException(String message) {
        super(message);
    }
}
