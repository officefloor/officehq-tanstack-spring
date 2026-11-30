package net.officefloor.hq.app.person;

import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim dated after the person's retirement date. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class PersonRetiredException extends RuntimeException {

    public PersonRetiredException(String name, LocalDate retiredFrom, LocalDate date) {
        super(name + " is retired from " + retiredFrom + "; a claim dated " + date + " is after it");
    }
}
