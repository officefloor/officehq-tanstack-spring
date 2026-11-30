package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The user who opened or last edited a claim tried to settle it: a second person must settle it (four eyes). */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class SelfSettleException extends RuntimeException {

    public SelfSettleException(Long id, String user) {
        super("Claim " + id + " was opened or last edited by " + user + ", who cannot also settle it");
    }
}
