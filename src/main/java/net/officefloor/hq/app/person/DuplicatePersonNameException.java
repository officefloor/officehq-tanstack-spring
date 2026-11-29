package net.officefloor.hq.app.person;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A person name already in use on the sheet (compared without case, ignoring surrounding spaces). */
@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicatePersonNameException extends RuntimeException {

    public DuplicatePersonNameException(String sheetId, String name) {
        super("The name " + name + " is already in use on sheet " + sheetId);
    }
}
