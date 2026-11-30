package net.officefloor.hq.app.claim;

import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A settle of a claim that is deferred: it cannot be settled until the sheet's today reaches its date. */
@ResponseStatus(HttpStatus.CONFLICT)
public class ClaimDeferredException extends RuntimeException {

    public ClaimDeferredException(Long id, LocalDate until) {
        super("Claim " + id + " is deferred until " + until);
    }
}
