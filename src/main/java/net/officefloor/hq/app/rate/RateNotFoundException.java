package net.officefloor.hq.app.rate;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** No rate of the grade from the date. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class RateNotFoundException extends RuntimeException {

    public RateNotFoundException(Object grade, Object from) {
        super("There is no rate of grade " + grade + " from " + (from == null ? "the start" : from));
    }
}
