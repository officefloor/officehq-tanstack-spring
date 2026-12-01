package net.officefloor.hq.app.period;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A rollover undo refused: there is no rollover to undo, it was made by someone else or on an earlier
 *  sheet-today, or a claim belongs to a period it generated. */
@ResponseStatus(HttpStatus.CONFLICT)
public class RolloverUndoRefusedException extends RuntimeException {

    public RolloverUndoRefusedException(String message) {
        super(message);
    }
}
