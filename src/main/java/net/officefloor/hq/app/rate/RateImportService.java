package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The rate import box: each line {@code grade,rate,from,to} (from and to may be absent or blank) sets
 * a grade's rate exactly as the rate form would. Every line is checked with the rate form's rules
 * first; if any fails nothing is set and nothing is written. Blank lines are skipped.
 */
@Service
public class RateImportService {

    /** The rate form's rules: a grade, and a percent of 0.00 or more with up to two decimals. */
    private static final Pattern GRADE = Pattern.compile("[A-Z]{1,3}");
    private static final Pattern PCT = Pattern.compile("\\d{1,7}(\\.\\d{1,2})?");

    private record Line(String grade, BigDecimal pct, LocalDate from, LocalDate to) {
    }

    private final RateService rates;

    public RateImportService(RateService rates) {
        this.rates = rates;
    }

    /** Set a rate per line, in order; how many were set. */
    @Transactional
    public int importRates(String sheetId, String text, String by) {
        List<Line> lines = new ArrayList<>();
        int n = 0;
        for (String raw : text.split("\\r?\\n")) {
            n++;
            if (raw.isBlank()) {
                continue;
            }
            lines.add(parse(raw, n));
        }
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to import");
        }
        for (Line l : lines) {
            rates.set(sheetId, l.grade(), l.pct(), l.from(), l.to(), by);
        }
        return lines.size();
    }

    private static Line parse(String raw, int n) {
        String[] f = raw.split(",", -1);
        if (f.length < 2 || f.length > 4) {
            throw refused(n, "a line is grade,rate,from,to");
        }
        String grade = f[0].trim();
        if (!GRADE.matcher(grade).matches()) {
            throw refused(n, "the grade must be one of the sheet's grades");
        }
        String pctText = f[1].trim();
        if (!PCT.matcher(pctText).matches()) {
            throw refused(n, "the rate must be 0.00 or more with up to two decimals");
        }
        BigDecimal pct = new BigDecimal(pctText).setScale(2, RoundingMode.UNNECESSARY);
        LocalDate from = date(f.length > 2 ? f[2] : null, n, "from");
        LocalDate to = date(f.length > 3 ? f[3] : null, n, "to");
        if (from != null && to != null && to.isBefore(from)) {
            throw refused(n, "the to-date is before the from-date");
        }
        return new Line(grade, pct, from, to);
    }

    private static LocalDate date(String value, int n, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw refused(n, "the " + name + "-date must be yyyy-mm-dd");
        }
    }

    private static ResponseStatusException refused(int line, String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "line " + line + ": " + why);
    }
}
