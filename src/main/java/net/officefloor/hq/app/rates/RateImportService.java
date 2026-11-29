package net.officefloor.hq.app.rates;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.people.Grade;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The rate import box: lines of grade,rate,from,to (from and to may be absent or blank), blank lines skipped. Every
 *  line is checked first by the rate form's rules; one bad line refuses the import and sets nothing. Otherwise each
 *  line is set in order exactly as the rate form sets it. */
@Service
public class RateImportService {

    private static final java.util.regex.Pattern RATE = java.util.regex.Pattern.compile("\\d{1,5}(\\.\\d{1,2})?");
    private static final java.util.regex.Pattern DATE = java.util.regex.Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private record Line(Grade grade, BigDecimal rate, LocalDate from, LocalDate to) {}

    private final RateService rates;
    private final net.officefloor.hq.app.people.SheetGradeRepository sheetGrades;

    public RateImportService(RateService rates, net.officefloor.hq.app.people.SheetGradeRepository sheetGrades) {
        this.sheetGrades = sheetGrades;
        this.rates = rates;
    }

    /** How many rates were set. */
    @Transactional
    public int importRates(String sheetId, String user, String text) {
        List<Line> lines = parse(text);
        for (Line l : lines) {
            if (!net.officefloor.hq.app.people.GradeService.isGradeOf(sheetGrades, sheetId, l.grade())) throw refused();
        }
        for (Line l : lines) rates.set(sheetId, user, l.grade(), l.from(), l.to(), l.rate());
        return lines.size();
    }

    private static List<Line> parse(String text) {
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\\r?\\n|\\r", -1)) {
            if (raw.isBlank()) continue;
            String[] f = raw.split(",", -1);
            if (f.length < 2 || f.length > 4) throw refused();
            Grade grade;
            try {
                grade = Grade.valueOf(f[0].trim());
            } catch (IllegalArgumentException e) {
                throw refused();
            }
            String rate = f[1].trim();
            if (!RATE.matcher(rate).matches()) throw refused();
            LocalDate from = date(f.length > 2 ? f[2] : null);
            LocalDate to = date(f.length > 3 ? f[3] : null);
            if (from != null && to != null && to.isBefore(from)) throw refused();
            lines.add(new Line(grade, new BigDecimal(rate).setScale(2, RoundingMode.UNNECESSARY), from, to));
        }
        if (lines.isEmpty()) throw refused();
        return lines;
    }

    private static LocalDate date(String value) {
        if (value == null || value.isBlank()) return null;
        String v = value.trim();
        if (!DATE.matcher(v).matches()) throw refused();
        try {
            return LocalDate.parse(v);
        } catch (DateTimeParseException e) {
            throw refused();
        }
    }

    private static ResponseStatusException refused() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "bad rate line");
    }
}
