package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Four eyes: the user who opened a claim may not settle it. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class SelfSettleException extends RuntimeException {
    public SelfSettleException(Long id, String user) {
        super("Claim " + id + " was opened by " + user + ", who cannot also settle it");
    }
}
