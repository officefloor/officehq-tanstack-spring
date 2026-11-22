package net.officefloor.hq.app.rate;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A rate whose to-date is before its from-date. */
@ResponseStatus(HttpStatus.CONFLICT)
public class RateRefusedException extends RuntimeException {

    public RateRefusedException(Object grade, Object from, Object to) {
        super("A rate of grade " + grade + " cannot end (" + to + ") before it starts (" + from + ")");
    }
}
