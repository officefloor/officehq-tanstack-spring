package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The user who opened a claim cannot settle it. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimFourEyesException extends RuntimeException {
    public ClaimFourEyesException(Long id, String user) {
        super("Claim " + id + " was opened by " + user + ", who cannot settle it");
    }
}
