package net.officefloor.hq.app.transfer;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * A transfer that may not be made: by anyone but a steward, of a retired person, to the sheet's own
 * id, an archived sheet, a retired person to merge into, or a contact already on the other sheet.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class PersonTransferRefusedException extends RuntimeException {
    public PersonTransferRefusedException(String message) {
        super(message);
    }
}
