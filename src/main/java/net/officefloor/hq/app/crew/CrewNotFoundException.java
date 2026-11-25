package net.officefloor.hq.app.crew;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A crew name that is not on the sheet. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class CrewNotFoundException extends RuntimeException {
    public CrewNotFoundException(String sheetId, String name) {
        super("No crew " + name + " on sheet " + sheetId);
    }
}
