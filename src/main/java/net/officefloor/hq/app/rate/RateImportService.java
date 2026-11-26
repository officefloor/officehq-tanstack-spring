package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * The rate import box: each non-blank line {@code grade,rate,from,to} (the from- and to-dates may be
 * absent or blank) sets a rate, in order, exactly as the rate form would ({@link RateService#set}).
 * Every line is first checked with the rate form's rules; when any is refused, nothing is set or
 * audited.
 */
@Service
public class RateImportService {

    private record Line(String grade, BigDecimal pct, LocalDate from, LocalDate to) {}

    private final RateService rates;
    private final SheetService sheets;

    public RateImportService(RateService rates, SheetService sheets) {
        this.rates = rates;
        this.sheets = sheets;
    }

    /** Sets every line's rate; returns how many were set. */
    @Transactional
    public int importRates(String sheetId, String user, String text) {
        List<String> grades = sheets.get(sheetId).gradeList();
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\\R")) {
            if (!raw.isBlank()) {
                lines.add(parse(raw, grades));
            }
        }
        if (lines.isEmpty()) {
            throw new BadRateImportException("Nothing to import");
        }
        for (Line line : lines) {
            rates.set(sheetId, user, line.grade(), line.from(), line.to(), line.pct());
        }
        return lines.size();
    }

    private static Line parse(String raw, List<String> grades) {
        String[] parts = raw.split(",", -1);
        if (parts.length < 2 || parts.length > 4) {
            throw new BadRateImportException("A line is grade,rate,from,to: " + raw);
        }
        String grade = parts[0].strip();
        if (!grades.contains(grade)) {
            throw new BadRateImportException("No grade " + grade);
        }
        BigDecimal pct;
        try {
            pct = new BigDecimal(parts[1].strip());
        } catch (NumberFormatException e) {
            throw new BadRateImportException("Not a rate: " + raw);
        }
        // The rate form's rules: 0.00 or more, at most two decimals and five integer digits.
        if (pct.signum() < 0 || pct.scale() > 2 || pct.precision() - pct.scale() > 5) {
            throw new BadRateImportException("A rate is 0.00 or more with at most two decimals: " + raw);
        }
        LocalDate from = parts.length > 2 ? date(parts[2].strip(), raw) : null;
        LocalDate to = parts.length > 3 ? date(parts[3].strip(), raw) : null;
        if (from != null && to != null && to.isBefore(from)) {
            throw new BadRateImportException("A to-date before the from-date: " + raw);
        }
        return new Line(grade, pct, from, to);
    }

    private static LocalDate date(String text, String raw) {
        if (text.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new BadRateImportException("Not a date (yyyy-mm-dd): " + raw);
        }
    }

    /** A pasted line the rate form would refuse, or nothing to import: 400, nothing set. */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public static class BadRateImportException extends RuntimeException {
        BadRateImportException(String message) {
            super(message);
        }
    }
}
