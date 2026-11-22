package net.officefloor.hq.app.template;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A template that may not be saved (blank name, or an amount the claim form refuses), or one not on the sheet. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimTemplateRefusedException extends RuntimeException {
    public ClaimTemplateRefusedException(String message) {
        super(message);
    }
}
