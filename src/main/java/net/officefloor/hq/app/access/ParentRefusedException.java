package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A parent sheet refused: the sheet itself, a sheet that has this sheet as an ancestor, or a sheet never loaded. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ParentRefusedException extends RuntimeException {
    public ParentRefusedException(String message) {
        super(message);
    }
}
