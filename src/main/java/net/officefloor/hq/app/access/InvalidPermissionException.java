package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A permission matrix entry that is not a comma separated list of roles. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidPermissionException extends RuntimeException {

    public InvalidPermissionException(String message) {
        super(message);
    }
}
