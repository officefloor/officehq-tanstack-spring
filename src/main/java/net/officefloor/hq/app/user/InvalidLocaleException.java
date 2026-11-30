package net.officefloor.hq.app.user;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A locale no user may choose. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidLocaleException extends RuntimeException {

    public InvalidLocaleException(String locale) {
        super("Unknown locale: " + locale);
    }
}
