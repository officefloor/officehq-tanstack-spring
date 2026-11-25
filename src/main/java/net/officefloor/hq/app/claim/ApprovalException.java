package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Only a steward approves or rejects a PENDING claim, and never the user who opened it approves it. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ApprovalException extends RuntimeException {
    public ApprovalException(String message) {
        super(message);
    }
}
