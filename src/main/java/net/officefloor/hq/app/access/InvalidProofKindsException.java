package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Proof kinds refused: the list names something other than receipt or photo. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidProofKindsException extends RuntimeException {

    public InvalidProofKindsException(String list) {
        super("Proof kinds are a comma separated list of receipt and photo, not: " + list);
    }
}
