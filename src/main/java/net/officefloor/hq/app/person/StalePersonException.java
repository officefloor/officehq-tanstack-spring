package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A save from an editor that loaded an older version of the person than the one now stored. */
@ResponseStatus(HttpStatus.PRECONDITION_FAILED)
public class StalePersonException extends RuntimeException {
    public StalePersonException(String sheetId, Long id) {
        super("Person " + id + " on sheet " + sheetId + " was saved by someone else in the meantime");
    }
}
