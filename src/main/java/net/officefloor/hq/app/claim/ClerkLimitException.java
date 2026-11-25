package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A clerk may settle only a claim whose due is at or below the sheet's clerk limit. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
public class ClerkLimitException extends RuntimeException {
    public ClerkLimitException(Long id, String user, BigDecimal due, BigDecimal limit) {
        super("Claim " + id + " has due " + due.toPlainString() + ", above the clerk limit "
                + limit.toPlainString() + ": " + user + ", a clerk, cannot settle it");
    }
}
