package net.officefloor.hq.app.sheet;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A change asked for on an archived sheet, on which nothing may change. */
@ResponseStatus(HttpStatus.CONFLICT)
public class SheetArchivedException extends RuntimeException {
    public SheetArchivedException(String id) {
        super("Sheet " + id + " is archived and may not be changed");
    }
}
