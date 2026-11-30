package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim of a person flagged on the sheet's today, opened by someone other than a steward. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class FlaggedPersonException extends RuntimeException {

    public FlaggedPersonException(String name, String reason) {
        super(name + " is flagged (" + reason + "): only a steward may open their claims");
    }
}
