package net.officefloor.hq.app.access;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** A policy date that is not a real date. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidPolicyDateException extends RuntimeException {

    public InvalidPolicyDateException(String date) {
        super("No date " + date + ": a policy date is a date (YYYY-MM-DD) or blank");
    }
}
