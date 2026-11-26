package net.officefloor.hq.app.grade;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A grade that is not one of the sheet's grades. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class UnknownGradeException extends RuntimeException {
    public UnknownGradeException(String message) {
        super(message);
    }
}
