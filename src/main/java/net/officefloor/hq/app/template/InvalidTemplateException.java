package net.officefloor.hq.app.template;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A template that cannot be saved: a blank name, or an amount the claim form would refuse. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidTemplateException extends RuntimeException {

    public InvalidTemplateException(String message) {
        super(message);
    }
}
