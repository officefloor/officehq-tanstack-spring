package net.officefloor.hq.app.access;

import java.math.BigDecimal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A clerk tried to settle a claim whose due is above the sheet's clerk limit. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ClerkLimitException extends RuntimeException {

    public ClerkLimitException(Long id, String user, BigDecimal due, BigDecimal limit) {
        super("Claim " + id + " is due " + due.toPlainString() + ", above the clerk limit "
                + limit.toPlainString() + ": " + user + " is a clerk and cannot settle it");
    }
}
