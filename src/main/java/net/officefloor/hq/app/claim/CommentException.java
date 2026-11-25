package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A comment refused: an empty one. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class CommentException extends RuntimeException {
    public CommentException(String message) {
        super(message);
    }
}
