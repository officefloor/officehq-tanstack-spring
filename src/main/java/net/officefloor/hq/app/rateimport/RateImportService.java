package net.officefloor.hq.app.rateimport;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.rate.RateService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import rates: each line {@code grade,rate,from,to} (from and to may be absent or blank; blank
 * lines are skipped) sets the grade's rate, in order, exactly as the rate form would, each change
 * followed by its own rollup. Every line is checked first under the rate form's rules: if any line
 * is refused, nothing is set and nothing is written.
 */
@Service
public class RateImportService {

    /** A rate as the rate form takes it: 0.00 to 99999.99, with up to two decimals. */
    private static final Pattern PCT = Pattern.compile("\\d{1,5}(\\.\\d{1,2})?");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
            .withResolverStyle(ResolverStyle.STRICT);

    private record Line(Grade grade, BigDecimal pct, LocalDate from, LocalDate to) {
    }

    /** How many rates were set. */
    public record Result(int set) {
    }

    private final RateService rates;
    private final RollupService rollup;

    private final net.officefloor.hq.app.grade.GradeCatalog grades;

    public RateImportService(RateService rates, RollupService rollup, net.officefloor.hq.app.grade.GradeCatalog grades) {
        this.grades = grades;
        this.rates = rates;
        this.rollup = rollup;
    }

    /** Sets a rate per imported line, in order, or none when any line is refused. */
    @Transactional
    public Result importRates(String sheet, String user, String text) {
        List<Line> lines = parse(sheet, text);
        for (Line l : lines) {
            rollup.change(sheet, user, () -> rates.set(sheet, user, l.grade(), l.from(), l.to(), l.pct()));
        }
        return new Result(lines.size());
    }

    private List<Line> parse(String sheet, String text) {
        List<Line> lines = new ArrayList<>();
        String[] all = (text == null ? "" : text).split("\\r?\\n");
        for (int i = 0; i < all.length; i++) {
            int n = i + 1;
            String raw = all[i];
            if (raw.isBlank()) {
                continue;
            }
            String[] f = raw.split(",", -1);
            if (f.length < 2 || f.length > 4) {
                throw new RateImportRefusedException("Line " + n + " must read grade,rate,from,to");
            }
            Grade grade;
            try {
                grade = Grade.valueOf(f[0].strip());
            } catch (IllegalArgumentException e) {
                throw new RateImportRefusedException("Line " + n + " has no grade of the sheet");
            }
            if (!grades.has(sheet, grade)) {
                throw new RateImportRefusedException("Line " + n + " has no grade of the sheet");
            }
            String p = f[1].strip();
            if (!PCT.matcher(p).matches()) {
                throw new RateImportRefusedException(
                        "Line " + n + " needs a rate of 0.00 or more, with up to two decimals");
            }
            LocalDate from = date(f.length > 2 ? f[2] : "", n, "from");
            LocalDate to = date(f.length > 3 ? f[3] : "", n, "to");
            if (from != null && to != null && to.isBefore(from)) {
                throw new RateImportRefusedException("Line " + n + " has a to-date before its from-date");
            }
            lines.add(new Line(grade, new BigDecimal(p), from, to));
        }
        if (lines.isEmpty()) {
            throw new RateImportRefusedException("Import at least one line");
        }
        return lines;
    }

    private static LocalDate date(String s, int n, String which) {
        String d = s.strip();
        if (d.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(d, DATE);
        } catch (DateTimeParseException e) {
            throw new RateImportRefusedException("Line " + n + " has a " + which + "-date that is not YYYY-MM-DD");
        }
    }
}
