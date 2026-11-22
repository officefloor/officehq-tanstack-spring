package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Only a steward other than its opener approves a pending claim; only a steward rejects one. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ClaimApprovalException extends RuntimeException {
    public ClaimApprovalException(String message) {
        super(message);
    }
}
