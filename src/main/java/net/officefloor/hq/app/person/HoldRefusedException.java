package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A hold whose to-date is before its from-date. */
@ResponseStatus(HttpStatus.CONFLICT)
public class HoldRefusedException extends RuntimeException {

    public HoldRefusedException(String name, Object from, Object to) {
        super("A hold on " + name + " cannot end (" + to + ") before it starts (" + from + ")");
    }
}
