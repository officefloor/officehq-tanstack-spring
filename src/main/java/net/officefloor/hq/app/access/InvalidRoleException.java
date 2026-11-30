package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A role that is neither clerk nor steward. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidRoleException extends RuntimeException {

    public InvalidRoleException(String role) {
        super("No role " + role + ": a role is clerk or steward");
    }
}
