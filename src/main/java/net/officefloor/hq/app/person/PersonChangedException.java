package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A save made from a version of the person that someone else has saved over since it was loaded. */
@ResponseStatus(HttpStatus.PRECONDITION_FAILED)
public class PersonChangedException extends RuntimeException {

    public PersonChangedException(String sheetId, Long id) {
        super("Person " + id + " on sheet " + sheetId + " was changed by someone else");
    }
}
