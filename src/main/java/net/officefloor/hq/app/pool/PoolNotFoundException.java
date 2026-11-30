package net.officefloor.hq.app.pool;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pool the sheet does not have. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class PoolNotFoundException extends RuntimeException {

    public PoolNotFoundException(String name) {
        super("No pool named " + name);
    }
}
