package net.officefloor.hq.app.template;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A claim asked for from a template the sheet does not have. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class TemplateNotFoundException extends RuntimeException {

    public TemplateNotFoundException(String name) {
        super("No claim template named " + name);
    }
}
