package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A change asked for by a viewer, who may change nothing on the sheet. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ViewerRefusedException extends RuntimeException {
    public ViewerRefusedException(String sheet, String user) {
        super(user + " is a viewer on sheet " + sheet + " and may change nothing");
    }
}
