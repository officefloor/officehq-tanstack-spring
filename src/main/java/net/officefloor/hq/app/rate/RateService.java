package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.ClaimRepository;
import java.util.Objects;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingsService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The rate set for each grade on each sheet. */
@Service
public class RateService {

    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RateChain chain;
    private final RateVersionRepository versions;
    private final ClaimRepository claims;
    private final SettingsService settings;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup, RateChain chain,
            RateVersionRepository versions, ClaimRepository claims, SettingsService settings) {
        this.settings = settings;
        this.claims = claims;
        this.versions = versions;
        this.chain = chain;
        this.rollup = rollup;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /**
     * The sheet's own rates, by grade then from-date, then those of its ancestors it falls back to
     * (each tagged with its level); a grade with no rate is absent.
     */
    @Transactional
    public List<Rate> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return chain.of(sheetId);
    }

    /**
     * Set the rate for a grade from a date (null: from the beginning of time). When the grade already
     * has a rate from that date, the value it replaces is kept as an older version and the new value
     * becomes the newest version, the one in force. It applies through its to-date when one is given; a to-date
     * before the from-date is refused.
     * <p>
     * A rate saved with a from-date on or after the sheet's today is forward-only: it applies only to
     * claims added after it is saved; claims already on the sheet keep the rates that applied to
     * them. One with no from-date, or a from-date before the sheet's today, applies to every claim.
     */
    @Transactional
    public Rate set(String sheetId, String user, String grade, LocalDate from, LocalDate to, BigDecimal pct) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A rate's to-date is on or after its from-date.");
        }
        Sheet sheet = sheets.load(sheetId, user);
        if (!sheet.hasGrade(grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such grade: " + grade);
        }
        LocalDate today = sheet.getToday();
        Long afterClaim = from != null && today != null && !from.isBefore(today) ? claims.maxId() : null;
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Rate rate = (from == null
                ? rates.findBySheetIdAndGradeAndFromIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFrom(sheetId, grade, from)).orElse(null);
        if (rate == null) {
            rate = new Rate(sheetId, grade, from, to, pct, afterClaim);
        } else {
            versions.save(rate.replaceWith(pct, to, afterClaim));
        }
        Rate saved = rates.saveAndFlush(rate);
        List<String> fields = new ArrayList<>(
                List.of("grade=" + saved.getGrade(), "rate=" + saved.getPct().toPlainString()));
        if (saved.getFrom() != null) {
            fields.add("from=" + saved.getFrom());
        }
        if (saved.getTo() != null) {
            fields.add("to=" + saved.getTo());
        }
        audit.change("RATE_SET", sheetId, user, fields.toArray(String[]::new));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /**
     * A steward withdraws the newest version of the sheet's own rate for a grade from a date (null:
     * from the beginning of time): the version before it, when there is one, applies again; with none
     * before it the rate is gone. Audits RATE_WITHDRAWN, then the rollup lines. Refused (403) for
     * anyone but a steward; (404) when the sheet has no such rate.
     */
    @Transactional
    public void withdraw(String sheetId, String user, String grade, LocalDate from) {
        sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can withdraw a rate.");
        }
        Rate rate = (from == null
                ? rates.findBySheetIdAndGradeAndFromIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFrom(sheetId, grade, from))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such rate."));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        RateVersion previous = versions.findBySheetIdAndGradeOrderByVersionAsc(sheetId, grade).stream()
                .filter(v -> Objects.equals(v.getFrom(), from) && v.getVersion() < rate.getVersion())
                .reduce((a, b) -> b).orElse(null);
        if (previous == null) {
            rates.delete(rate);
        } else {
            rate.restore(previous);
            rates.save(rate);
            versions.delete(previous);
        }
        rates.flush();
        List<String> fields = new ArrayList<>(List.of("grade=" + grade));
        if (from != null) {
            fields.add("from=" + from);
        }
        audit.change("RATE_WITHDRAWN", sheetId, user, fields.toArray(String[]::new));
        rollup.audit(sheetId, user, before);
    }

    private static final Pattern GRADE = Pattern.compile(Sheet.GRADE_CODE);
    private static final Pattern PCT = Pattern.compile("\\d{1,5}(\\.\\d{1,2})?");
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private record Line(String grade, BigDecimal pct, LocalDate from, LocalDate to) {
    }

    /**
     * Import pasted lines of grade,rate,from,to (from and to may be absent or blank; blank lines are
     * skipped). Every line is checked by the rate form's rules first: one bad line refuses the whole
     * import and nothing is set. Otherwise each is set in order, as the form sets it. Returns how many
     * were set.
     */
    @Transactional
    public int importRates(String sheetId, String user, String text) {
        List<Line> lines = new ArrayList<>();
        Sheet sheet = sheets.load(sheetId, user);
        int n = 0;
        for (String raw : text.split("\\r?\\n", -1)) {
            n++;
            if (raw.isBlank()) {
                continue;
            }
            Line line = parse(raw, n);
            if (!sheet.hasGrade(line.grade())) {
                throw bad(n, "the grade is not one of the sheet's grades");
            }
            lines.add(line);
        }
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paste at least one line of grade,rate,from,to.");
        }
        sheets.load(sheetId, user);
        for (Line l : lines) {
            set(sheetId, user, l.grade(), l.from(), l.to(), l.pct());
        }
        return lines.size();
    }

    private static Line parse(String raw, int n) {
        String[] f = raw.split(",", -1);
        if (f.length < 2 || f.length > 4) {
            throw bad(n, "a line is grade,rate,from,to");
        }
        String grade = f[0].trim();
        if (!GRADE.matcher(grade).matches()) {
            throw bad(n, "the grade is one to three capital letters");
        }
        String pct = f[1].trim();
        if (!PCT.matcher(pct).matches()) {
            throw bad(n, "a rate is a percent, 0.00 or more, with up to two decimals");
        }
        LocalDate from = date(f.length > 2 ? f[2] : "", n, "from-date");
        LocalDate to = date(f.length > 3 ? f[3] : "", n, "to-date");
        if (from != null && to != null && to.isBefore(from)) {
            throw bad(n, "a rate's to-date is on or after its from-date");
        }
        return new Line(grade, new BigDecimal(pct).setScale(2), from, to);
    }

    private static LocalDate date(String s, int n, String what) {
        String t = s.trim();
        if (t.isEmpty()) {
            return null;
        }
        if (DATE.matcher(t).matches()) {
            try {
                return LocalDate.parse(t);
            } catch (DateTimeParseException e) {
                // falls through to the refusal
            }
        }
        throw bad(n, "a " + what + " is a date (yyyy-mm-dd), or blank");
    }

    private static ResponseStatusException bad(int n, String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Line " + n + ": " + why + ".");
    }
}
