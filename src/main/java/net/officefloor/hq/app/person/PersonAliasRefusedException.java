package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An alias that is blank, or equals (as names are compared) a name or alias on the sheet. */
@ResponseStatus(HttpStatus.CONFLICT)
public class PersonAliasRefusedException extends RuntimeException {
    public PersonAliasRefusedException(String message) {
        super(message);
    }
}
