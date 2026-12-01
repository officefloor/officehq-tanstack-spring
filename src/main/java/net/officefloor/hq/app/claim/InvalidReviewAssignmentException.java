package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A review assignment refused: the claim is not in REVIEW, or no user is given. */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidReviewAssignmentException extends RuntimeException {

    public InvalidReviewAssignmentException(String message) {
        super(message);
    }
}
