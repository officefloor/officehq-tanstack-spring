package net.officefloor.hq.app.rate;

import jakarta.validation.Validator;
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

/** The rate import box: lines of {@code grade,rate,from,to} (from and to may be absent or blank),
 *  blank lines skipped. Every line is checked with the rate form's rules first; then each is set in
 *  order exactly as the rate form would set it. The whole import is one change, so one refused line
 *  refuses it all and (audit being written on commit) records nothing. */
@Service
public class ImportRatesService {

    private final SheetService sheets;
    private final RateService rates;
    private final Validator validator;

    private final net.officefloor.hq.app.grade.GradeService grades;

    public ImportRatesService(SheetService sheets, RateService rates, Validator validator,
            net.officefloor.hq.app.grade.GradeService grades) {
        this.grades = grades;
        this.sheets = sheets;
        this.rates = rates;
        this.validator = validator;
    }

    /** A checked line: the grade and the rate form's request. */
    private record Line(String grade, RateController.RateRequest request) {}

    /** Sets every line's rate, in order; returns how many were set. */
    @Transactional
    public int importRates(String sheetId, String user, String text) {
        sheets.lock(sheetId, user);
        List<Line> lines = new ArrayList<>();
        int number = 0;
        for (String raw : text.split("\\r?\\n|\\r")) {
            number++;
            if (raw.isBlank()) {
                continue;
            }
            Line line = parse(number, raw);
            if (!grades.isGrade(sheetId, line.grade())) {
                throw refused("line " + number + " has an unknown grade");
            }
            lines.add(line);
        }
        if (lines.isEmpty()) {
            throw refused("nothing to import");
        }
        for (Line line : lines) {
            RateController.RateRequest r = line.request();
            rates.set(sheetId, user, line.grade(), r.from(), r.to(), r.pct());
        }
        return lines.size();
    }

    private Line parse(int number, String raw) {
        String[] f = raw.split(",", -1);
        if (f.length < 2 || f.length > 4) {
            throw refused("line " + number + " needs grade,rate,from,to");
        }
        String grade = f[0].strip();
        if (!grade.matches("[A-Z]{1,3}")) {
            throw refused("line " + number + " has an unknown grade");
        }
        BigDecimal pct;
        LocalDate from;
        LocalDate to;
        try {
            pct = new BigDecimal(f[1].strip());
            from = date(f.length > 2 ? f[2] : "");
            to = date(f.length > 3 ? f[3] : "");
        } catch (NumberFormatException | DateTimeParseException e) {
            throw refused("line " + number + " has a bad rate or date");
        }
        RateController.RateRequest request = new RateController.RateRequest(pct, from, to);
        if (!validator.validate(request).isEmpty()) {
            throw refused("line " + number + " is not a valid rate");
        }
        return new Line(grade, request);
    }

    private static LocalDate date(String s) {
        String t = s.strip();
        return t.isEmpty() ? null : LocalDate.parse(t);
    }

    private static ResponseStatusException refused(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }
}
