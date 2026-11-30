package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A settle or approval of a claim due above the proof threshold that has no proof yet, or none of a kind the sheet's proof kinds list. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class ProofRequiredException extends RuntimeException {

    public ProofRequiredException(Long id) {
        super("Claim " + id + " is due above the proof threshold and has no proof");
    }

    /** One that lacks a proof of a kind the sheet's proof kinds list. */
    public ProofRequiredException(Long id, ProofKind kind) {
        super("Claim " + id + " is due above the proof threshold and has no " + kind.key() + " proof");
    }
}
