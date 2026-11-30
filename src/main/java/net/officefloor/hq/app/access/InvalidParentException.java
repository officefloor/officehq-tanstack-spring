package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A parent sheet refused: the sheet itself, a sheet with this one as an ancestor, or one never loaded. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidParentException extends RuntimeException {

    public InvalidParentException(String message) {
        super(message);
    }
}
