package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Four eyes: the user who opened or last edited a claim may not settle it. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class SelfSettleException extends RuntimeException {
    public SelfSettleException(Long id, String user) {
        this(id, user, "opened");
    }

    public SelfSettleException(Long id, String user, String how) {
        super("Claim " + id + " was " + how + " by " + user + ", who cannot also settle it");
    }
}
