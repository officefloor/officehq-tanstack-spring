package net.officefloor.hq.app.grade;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A grade refused: not a code of one to three capital letters, already a grade of the sheet (on
 *  adding one), or not a grade of the sheet (on choosing one). */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidGradeException extends RuntimeException {

    public InvalidGradeException(String message) {
        super(message);
    }
}
