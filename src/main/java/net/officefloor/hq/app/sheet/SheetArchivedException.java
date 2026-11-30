package net.officefloor.hq.app.sheet;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A change to an archived sheet: every change to it is refused. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class SheetArchivedException extends RuntimeException {

    public SheetArchivedException(String id) {
        super("Sheet " + id + " is archived");
    }
}
