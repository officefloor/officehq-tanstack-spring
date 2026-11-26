package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A review that cannot be assigned: the claim is not REVIEW. */
@ResponseStatus(HttpStatus.CONFLICT)
public class AssignReviewException extends RuntimeException {
    public AssignReviewException(String message) {
        super(message);
    }
}
