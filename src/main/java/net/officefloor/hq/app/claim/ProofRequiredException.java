package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A settle or approve refused: the claim's due is above the proof threshold on its date and it has no proof. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class ProofRequiredException extends RuntimeException {
    public ProofRequiredException(String message) {
        super(message);
    }
}
