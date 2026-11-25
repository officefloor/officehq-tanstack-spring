package net.officefloor.hq.app.pool;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * A pool member that is a pool and may not be added: it is already a member of a pool, it would
 * contain itself through a chain, or the chain of pools would be more than three deep.
 */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class PoolNestingException extends RuntimeException {
    public PoolNestingException(String message) {
        super(message);
    }
}
