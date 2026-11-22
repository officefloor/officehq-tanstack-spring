package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The claim cannot be opened because its due is above the note threshold in force on its date and
 *  its note is empty. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimNoteException extends RuntimeException {
    public ClaimNoteException(String message) {
        super(message);
    }
}
