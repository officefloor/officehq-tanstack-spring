package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A flag that may not be set: by anyone but a steward, or with a blank reason. */
@ResponseStatus(HttpStatus.CONFLICT)
public class FlagRefusedException extends RuntimeException {

    public FlagRefusedException(String message) {
        super(message);
    }
}
