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
import org.springframework.web.server.ResponseStatusException;

/**
 * Import rates: lines of {@code grade,rate,from,to} (from and to may be absent or blank), blank lines
 * skipped. Every line is checked first by the rate form's rules; then each is set in order as the form
 * sets it, in one transaction: if any line is refused nothing is set and nothing is audited.
 */
@Service
public class RateImportService {

    /** One parsed line. */
    record Line(String grade, BigDecimal pct, LocalDate from, LocalDate to) {
    }

    private final RateService rates;
    private final SheetService sheets;

    public RateImportService(RateService rates, SheetService sheets) {
        this.rates = rates;
        this.sheets = sheets;
    }

    /** Sets a rate per line, in order; returns how many were set. */
    @Transactional
    public int importRates(String sheetId, String text, String user) {
        sheets.get(sheetId);
        List<Line> lines = parse(text);
        for (Line l : lines) {
            rates.set(sheetId, l.grade(), l.from(), l.to(), l.pct(), user);
        }
        return lines.size();
    }

    private List<Line> parse(String text) {
        List<Line> lines = new ArrayList<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n|\\r")) {
            if (raw.isBlank()) {
                continue;
            }
            String[] f = raw.split(",", -1);
            if (f.length < 2 || f.length > 4) {
                throw refused("A line needs a grade and a rate, then an optional from-date and to-date");
            }
            String grade = f[0].strip();
            if (!grade.matches(net.officefloor.hq.app.grade.GradeService.CODE)) {
                throw refused("Invalid grade: " + grade);
            }
            String pct = f[1].strip();
            if (!pct.matches("\\d{1,5}(\\.\\d{1,2})?")) {
                throw refused("Invalid rate: " + pct);
            }
            LocalDate from = f.length > 2 ? date(f[2]) : null;
            LocalDate to = f.length > 3 ? date(f[3]) : null;
            if (from != null && to != null && to.isBefore(from)) {
                throw refused("The rate ends before it starts");
            }
            lines.add(new Line(grade, new BigDecimal(pct).setScale(2), from, to));
        }
        if (lines.isEmpty()) {
            throw refused("Nothing to import");
        }
        return lines;
    }

    private static LocalDate date(String field) {
        String s = field.strip();
        if (s.isEmpty()) {
            return null;
        }
        if (!s.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw refused("Invalid date: " + s);
        }
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw refused("Invalid date: " + s);
        }
    }

    private static ResponseStatusException refused(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }
}
