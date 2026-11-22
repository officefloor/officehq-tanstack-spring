package net.officefloor.hq.app.rateimport;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An imported line that does not read as grade,rate,from,to under the rate form's rules. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class RateImportRefusedException extends RuntimeException {
    public RateImportRefusedException(String message) {
        super(message);
    }
}
