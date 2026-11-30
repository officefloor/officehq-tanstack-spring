package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An action refused by the permission matrix: the user's role may not take it. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ActionRefusedException extends RuntimeException {

    public ActionRefusedException(String message) {
        super(message);
    }
}
