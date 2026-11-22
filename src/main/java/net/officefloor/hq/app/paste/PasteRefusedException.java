package net.officefloor.hq.app.paste;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pasted line that does not read as name,amount,date,note under the claim form's rules. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class PasteRefusedException extends RuntimeException {
    public PasteRefusedException(String message) {
        super(message);
    }
}
