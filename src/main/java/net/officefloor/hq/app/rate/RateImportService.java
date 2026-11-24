package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The rate import box: lines of grade,rate,from,to (from and to may be absent or blank). Every line
 * is checked first with the rate form's rules; if any fails nothing is set. Then each line is set in
 * order exactly as the form sets it ({@link RateService#set}), replacing a rate for the same grade
 * and from-date and writing RATE_SET. The whole import is one transaction, so a refusal changes
 * nothing and writes no audit record.
 */
@Service
public class RateImportService {

    private record Line(String grade, BigDecimal rate, LocalDate from, LocalDate to) {
    }

    private final RateService rates;

    public RateImportService(RateService rates) {
        this.rates = rates;
    }

    /** Set a rate per pasted line, all or none; how many were set. */
    @Transactional
    public int importRates(String sheetId, String user, String text) {
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\\r?\\n")) {
            if (!raw.isBlank()) {
                lines.add(parse(raw));
            }
        }
        if (lines.isEmpty()) {
            throw refused("Nothing to import");
        }
        for (Line l : lines) {
            rates.set(sheetId, user, l.grade(), l.from(), l.to(), l.rate());
        }
        return lines.size();
    }

    private static Line parse(String raw) {
        String[] f = raw.split(",", -1);
        if (f.length < 2 || f.length > 4) {
            throw refused("A line needs grade,rate and optionally from,to");
        }
        String grade = f[0].trim();
        if (!grade.matches("[A-Z]{1,3}")) {
            throw refused("Unknown grade");
        }
        String pct = f[1].trim();
        if (!pct.matches("\\d{1,5}(\\.\\d{1,2})?")) {
            throw refused("Enter a percent of 0.00 or more, with up to two decimals");
        }
        LocalDate from = f.length > 2 ? date(f[2]) : null;
        LocalDate to = f.length > 3 ? date(f[3]) : null;
        if (from != null && to != null && to.isBefore(from)) {
            throw refused("A rate cannot end before it starts");
        }
        return new Line(grade, new BigDecimal(pct), from, to);
    }

    private static LocalDate date(String s) {
        String t = s.trim();
        if (t.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(t);
        } catch (DateTimeParseException e) {
            throw refused("A date must be yyyy-mm-dd");
        }
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
