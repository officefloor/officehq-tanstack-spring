package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A proof added to a SETTLED or VOID claim. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ProofRefusedException extends RuntimeException {

    public ProofRefusedException(Long id, ClaimStatus status) {
        super("A proof cannot be added to claim " + id + ": it is " + status);
    }
}
