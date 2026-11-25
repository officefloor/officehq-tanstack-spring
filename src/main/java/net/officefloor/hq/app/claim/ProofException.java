package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A proof that cannot be added: the claim is SETTLED or VOID. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ProofException extends RuntimeException {
    public ProofException(String message) {
        super(message);
    }
}
