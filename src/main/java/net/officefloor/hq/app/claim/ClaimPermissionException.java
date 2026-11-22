package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The user's role is not allowed this action on the claim by the sheet's permission matrix. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ClaimPermissionException extends RuntimeException {
    public ClaimPermissionException(String message) {
        super(message);
    }
}
