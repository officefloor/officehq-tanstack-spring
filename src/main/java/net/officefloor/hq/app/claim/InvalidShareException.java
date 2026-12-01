package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A share refused: the holder is the claim's own person or already holds a share, the share is not
 *  more than 0.00, or the shares would total more than 100.00. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidShareException extends RuntimeException {

    public InvalidShareException(String message) {
        super(message);
    }
}
