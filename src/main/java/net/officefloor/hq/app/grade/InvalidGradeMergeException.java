package net.officefloor.hq.app.grade;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A grade merge refused: the same grade twice, a grade not of A, B or C, or into a retired grade. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidGradeMergeException extends RuntimeException {

    public InvalidGradeMergeException(String message) {
        super(message);
    }
}
