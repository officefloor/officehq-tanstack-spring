package net.officefloor.hq.app.grade;

import net.officefloor.hq.app.person.Grade;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A grade that is retired on the sheet: it may not be retired again, nor chosen for a person. */
@ResponseStatus(HttpStatus.CONFLICT)
public class GradeRetiredException extends RuntimeException {
    public GradeRetiredException(String sheet, Grade grade) {
        super("Grade " + grade + " is retired on sheet " + sheet);
    }
}
