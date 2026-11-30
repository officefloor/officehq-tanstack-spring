package net.officefloor.hq.app.pool;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pool that cannot be added (a blank or taken name), or a member that cannot join one (already in
 *  it, or a bad share). */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidPoolException extends RuntimeException {

    public InvalidPoolException(String message) {
        super(message);
    }
}
