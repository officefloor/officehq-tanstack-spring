package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** No claim with this id under the person on the sheet. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ClaimNotFoundException extends RuntimeException {
    public ClaimNotFoundException(String sheet, Long personId, Long id) {
        super("No claim " + id + " for person " + personId + " on sheet " + sheet);
    }
}
