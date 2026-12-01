package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Sets rates from pasted lines of grade,rate,from,to — all or none. */
@Service
public class RateImportService {

    private static final java.util.regex.Pattern GRADE = java.util.regex.Pattern.compile(net.officefloor.hq.app.grade.GradeService.CODE);
    private static final java.util.regex.Pattern PCT = java.util.regex.Pattern.compile("\\d{1,5}(\\.\\d{1,2})?");

    private record Line(String grade, BigDecimal pct, LocalDate from, LocalDate to) {
    }

    private final RateService rates;
    private final SheetService sheets;
    private final ViewerGuard viewers;

    private final net.officefloor.hq.app.grade.GradeService grades;

    public RateImportService(RateService rates, SheetService sheets, ViewerGuard viewers,
            net.officefloor.hq.app.grade.GradeService grades) {
        this.grades = grades;
        this.rates = rates;
        this.sheets = sheets;
        this.viewers = viewers;
    }

    /**
     * Check every non-blank line with the rate form's rules; when all pass, set each in order exactly
     * as the form would (replacing a rate for the same grade and from-date, writing RATE_SET). Refused
     * — nothing set — when any line fails or there is no line. How many were set.
     */
    @Transactional
    public int importRates(String sheetId, String user, String text) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        List<Line> lines = new ArrayList<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n")) {
            if (raw.isBlank()) {
                continue;
            }
            Line line = parse(raw);
            if (!grades.isGrade(sheetId, line.grade())) {
                throw refused("Not a grade of the sheet: " + raw);
            }
            lines.add(line);
        }
        if (lines.isEmpty()) {
            throw refused("No rates to import");
        }
        for (Line line : lines) {
            rates.set(sheetId, user, line.grade(), line.from(), line.to(), line.pct());
        }
        return lines.size();
    }

    private static Line parse(String raw) {
        String[] parts = raw.split(",", -1);
        if (parts.length < 2 || parts.length > 4) {
            throw refused("Not grade,rate,from,to: " + raw);
        }
        String grade = parts[0].trim();
        String pct = parts[1].trim();
        if (!GRADE.matcher(grade).matches() || !PCT.matcher(pct).matches()) {
            throw refused("Not a grade and rate: " + raw);
        }
        LocalDate from = parts.length > 2 ? date(parts[2]) : null;
        LocalDate to = parts.length > 3 ? date(parts[3]) : null;
        if (from != null && to != null && to.isBefore(from)) {
            throw refused("A to-date is not before the from-date: " + raw);
        }
        return new Line(grade, new BigDecimal(pct).setScale(2), from, to);
    }

    private static LocalDate date(String value) {
        String v = value.trim();
        if (v.isEmpty()) {
            return null;
        }
        if (!v.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw refused("Not a date: " + value);
        }
        try {
            return LocalDate.parse(v);
        } catch (DateTimeParseException e) {
            throw refused("Not a date: " + value);
        }
    }

    private static ResponseStatusException refused(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
