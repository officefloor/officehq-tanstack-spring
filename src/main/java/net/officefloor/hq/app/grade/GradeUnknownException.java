package net.officefloor.hq.app.grade;

import net.officefloor.hq.app.person.Grade;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A grade the sheet does not have. */
@ResponseStatus(HttpStatus.CONFLICT)
public class GradeUnknownException extends RuntimeException {
    public GradeUnknownException(String sheet, Grade grade) {
        super("Grade " + grade + " is not a grade of sheet " + sheet);
    }
}
