package net.officefloor.hq.app.claim;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An edit typing an amount for a claim with lines: its amount is its lines added up. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class ClaimAmountFromLinesException extends RuntimeException {

    public ClaimAmountFromLinesException(Long id) {
        super("Claim " + id + " has lines; its amount is its lines added up");
    }
}
