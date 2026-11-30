package net.officefloor.hq.app.crew;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A crew that cannot be added (a blank or taken name, no lead), or a member that cannot join one
 *  (its lead, or already in it). */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidCrewException extends RuntimeException {

    public InvalidCrewException(String message) {
        super(message);
    }
}
