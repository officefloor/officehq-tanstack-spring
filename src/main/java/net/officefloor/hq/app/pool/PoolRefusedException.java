package net.officefloor.hq.app.pool;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pool or pool member that may not be added (blank or taken name, person already in the pool, bad share). */
@ResponseStatus(HttpStatus.CONFLICT)
public class PoolRefusedException extends RuntimeException {
    public PoolRefusedException(String message) {
        super(message);
    }
}
