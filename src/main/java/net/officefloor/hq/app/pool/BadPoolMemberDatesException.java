package net.officefloor.hq.app.pool;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pool membership whose to-date is before its from-date. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class BadPoolMemberDatesException extends RuntimeException {
    public BadPoolMemberDatesException(String message) {
        super(message);
    }
}
