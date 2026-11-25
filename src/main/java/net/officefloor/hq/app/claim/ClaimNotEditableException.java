package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An edit of a claim that is no longer a DRAFT: an OPEN claim is voided and added anew instead. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimNotEditableException extends RuntimeException {
    public ClaimNotEditableException(Long id, ClaimStatus status) {
        super("Claim " + id + " is " + status + "; only a DRAFT claim can be edited");
    }
}
