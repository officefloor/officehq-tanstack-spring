package net.officefloor.hq.app.access;

import java.math.BigDecimal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A clerk cannot settle a claim whose due is above the sheet's clerk limit. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class ClerkLimitException extends RuntimeException {
    public ClerkLimitException(Long id, BigDecimal due, BigDecimal limit) {
        super("Claim " + id + " has due " + due + ", above the clerk limit " + limit);
    }
}
