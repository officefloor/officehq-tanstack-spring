package net.officefloor.hq.app.crew;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A crew or crew member that may not be added (blank or taken name, no lead, the lead or a member again). */
@ResponseStatus(HttpStatus.CONFLICT)
public class CrewRefusedException extends RuntimeException {
    public CrewRefusedException(String message) {
        super(message);
    }
}
