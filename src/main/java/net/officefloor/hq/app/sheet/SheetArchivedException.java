package net.officefloor.hq.app.sheet;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The sheet is archived: it stays visible, and every change to it is refused. */
@ResponseStatus(HttpStatus.CONFLICT)
public class SheetArchivedException extends RuntimeException {
    public SheetArchivedException(String id) {
        super("Sheet " + id + " is archived: it may not be changed");
    }
}
