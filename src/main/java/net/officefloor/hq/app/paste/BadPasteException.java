package net.officefloor.hq.app.paste;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A pasted line that cannot be read as name,amount,date,note, or that names no one on the sheet. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
public class BadPasteException extends RuntimeException {
    public BadPasteException(String message) {
        super(message);
    }
}
