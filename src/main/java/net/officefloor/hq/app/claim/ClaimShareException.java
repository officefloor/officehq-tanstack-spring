package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim cannot be shared: its status, the holder, or the shares' total refuses it. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimShareException extends RuntimeException {
    public ClaimShareException(String message) {
        super(message);
    }
}
