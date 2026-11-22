package net.officefloor.hq.app.statement;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A statement cancel refused: asked for by anyone but a steward, or for a person with no statement. */
@ResponseStatus(HttpStatus.CONFLICT)
public class StatementCancelRefusedException extends RuntimeException {
    public StatementCancelRefusedException(String message) {
        super(message);
    }
}
