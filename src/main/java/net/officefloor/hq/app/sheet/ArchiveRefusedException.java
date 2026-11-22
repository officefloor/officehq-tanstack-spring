package net.officefloor.hq.app.sheet;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An archive asked for by someone other than a steward. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ArchiveRefusedException extends RuntimeException {
    public ArchiveRefusedException(String message) {
        super(message);
    }
}
