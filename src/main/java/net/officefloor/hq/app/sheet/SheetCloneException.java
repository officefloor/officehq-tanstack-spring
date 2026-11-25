package net.officefloor.hq.app.sheet;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A clone refused: the sheet it would make has been used already. */
@ResponseStatus(HttpStatus.CONFLICT)
public class SheetCloneException extends RuntimeException {
    public SheetCloneException(String message) {
        super(message);
    }
}
