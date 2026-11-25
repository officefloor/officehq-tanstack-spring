package net.officefloor.hq.app.pool;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pool name already on the sheet, or a person already in the pool. */
@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicatePoolException extends RuntimeException {
    public DuplicatePoolException(String message) {
        super(message);
    }
}
