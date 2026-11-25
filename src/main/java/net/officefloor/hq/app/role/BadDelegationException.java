package net.officefloor.hq.app.role;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A delegation whose to-date is before its from-date. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class BadDelegationException extends RuntimeException {
    public BadDelegationException(String message) {
        super(message);
    }
}
