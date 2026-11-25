package net.officefloor.hq.app.crew;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A crew name already on the sheet, or a person already in the crew (its lead included). */
@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicateCrewException extends RuntimeException {
    public DuplicateCrewException(String message) {
        super(message);
    }
}
