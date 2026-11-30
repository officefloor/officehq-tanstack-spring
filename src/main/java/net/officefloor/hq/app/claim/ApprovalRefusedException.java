package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An approval or rejection of a PENDING claim by someone who may not make it: only a steward may,
 *  and never the one who opened the claim. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ApprovalRefusedException extends RuntimeException {

    public ApprovalRefusedException(String message) {
        super(message);
    }
}
