package net.officefloor.hq.app.rates;

import jakarta.validation.Validator;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The rate import box: each non-blank line is grade,rate,from,to (from and to may be absent or
 * blank). Every line is checked first with the rate form's rules; any refusal (a line the form
 * would refuse, or no lines at all) sets nothing. Otherwise every line is set in order exactly as
 * the rate form sets it (a new version of a rate for the same grade and from-date, writing RATE_SET), as
 * one change: all commit together or not at all.
 */
@Service
public class RateImportService {

    private final RateService rates;
    private final Validator validator;

    public RateImportService(RateService rates, Validator validator) {
        this.rates = rates;
        this.validator = validator;
    }

    /** Sets a rate per line, in order; returns how many were set. */
    @Transactional
    public int importRates(String sheetId, String user, String text) {
        List<RateRequest> lines = parse(text == null ? "" : text);
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no rates to import");
        }
        for (RateRequest line : lines) {
            rates.set(sheetId, user, line.grade(), line.rate(), line.from(), line.to());
        }
        return lines.size();
    }

    /** The lines as rate form requests, each passing the rate form's rules; else 400. */
    private List<RateRequest> parse(String text) {
        List<RateRequest> lines = new ArrayList<>();
        int n = 0;
        for (String raw : text.split("\\r?\\n")) {
            n++;
            if (raw.isBlank()) {
                continue;
            }
            String[] f = raw.split(",", -1);
            if (f.length < 2 || f.length > 4) {
                throw refused(n, "expected grade,rate,from,to");
            }
            RateRequest request = new RateRequest(f[0].strip(), f[1], f.length > 2 ? f[2] : "", f.length > 3 ? f[3] : "");
            if (!validator.validate(request).isEmpty()) {
                throw refused(n, "not a valid rate");
            }
            LocalDate from = dateOf(n, request.from());
            LocalDate to = dateOf(n, request.to());
            if (from != null && to != null && to.isBefore(from)) {
                throw refused(n, "to-date before from-date");
            }
            lines.add(request);
        }
        return lines;
    }

    private static LocalDate dateOf(int line, String value) {
        String date = value.strip();
        if (date.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw refused(line, "not a date: " + date);
        }
    }

    private static ResponseStatusException refused(int line, String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "line " + line + ": " + why);
    }
}
