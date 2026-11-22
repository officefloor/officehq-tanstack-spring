package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Only a DRAFT claim can be edited; an open claim is changed by voiding it and adding a new one. */
@ResponseStatus(HttpStatus.LOCKED)
public class ClaimNotEditableException extends RuntimeException {
    public ClaimNotEditableException(Long id, ClaimStatus status) {
        super("Claim " + id + " is " + status + "; only a DRAFT claim can be edited");
    }
}
