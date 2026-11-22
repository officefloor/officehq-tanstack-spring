package net.officefloor.hq.app.person;

import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim of a flagged person opened by anyone but a steward while the flag is in force. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class PersonFlaggedException extends RuntimeException {

    public PersonFlaggedException(String name, String reason, LocalDate until) {
        super(name + " is flagged (" + reason + ") until " + until + "; only a steward may open their claims");
    }
}
