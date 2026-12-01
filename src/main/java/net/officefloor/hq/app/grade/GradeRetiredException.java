package net.officefloor.hq.app.grade;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A retired grade chosen for a person: the grade is no longer on offer (410). */
@ResponseStatus(HttpStatus.GONE)
public class GradeRetiredException extends RuntimeException {

    public GradeRetiredException(String sheetId, String grade) {
        super("Grade " + grade + " is retired on sheet " + sheetId + " and cannot be chosen");
    }
}
