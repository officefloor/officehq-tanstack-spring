package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The comment cannot be added: its text is empty. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class ClaimCommentException extends RuntimeException {
    public ClaimCommentException(String message) {
        super(message);
    }
}
