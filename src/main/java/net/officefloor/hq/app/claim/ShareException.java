package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * A share refused: with the claim's own person or a person already holding a share, a share not
 * above 0.00 or taking the shares above 100.00, or a SETTLED, VOID or DELETED claim.
 */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class ShareException extends RuntimeException {
    public ShareException(String message) {
        super(message);
    }
}
