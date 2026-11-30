package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A settle or approval of a claim due above the proof threshold that has no proof yet. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class ProofRequiredException extends RuntimeException {

    public ProofRequiredException(Long id) {
        super("Claim " + id + " is due above the proof threshold and has no proof");
    }
}
