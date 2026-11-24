package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The openings paste box: lines of {@code name,period,amount}, each naming a person on the sheet
 *  (by name or alias, as names are compared), a period on the sheet (by name, ignoring case) and an
 *  amount of two decimals, 0.00 or more. Every line is checked before any is applied; one bad line
 *  refuses the whole paste, writing nothing. Each line then adds its amount to the person's opening
 *  balance for the period, which adds to their carried figure for it (a closed period keeps the
 *  figure fixed when it closed). Blank lines are skipped. */
@Service
public class OpeningService {

    /** How many lines went through. */
    public record Result(int added) {}

    private record Line(Person person, Period period, BigDecimal amount) {}

    private static final java.util.regex.Pattern AMOUNT = java.util.regex.Pattern.compile("\\d{1,12}\\.\\d{2}");

    private final SheetService sheets;
    private final PersonService people;
    private final PeriodRepository periods;
    private final Audit audit;

    public OpeningService(SheetService sheets, PersonService people, PeriodRepository periods, Audit audit) {
        this.sheets = sheets;
        this.people = people;
        this.periods = periods;
        this.audit = audit;
    }

    @Transactional
    public Result paste(String sheetId, String user, String text) {
        sheets.lock(sheetId, user);
        List<Period> sheetPeriods = periods.findBySheetIdOrderByFromDateAsc(sheetId);
        List<Line> lines = new ArrayList<>();
        int number = 0;
        for (String raw : text.split("\\r?\\n|\\r")) {
            number++;
            if (raw.isBlank()) {
                continue;
            }
            lines.add(parse(sheetId, sheetPeriods, number, raw));
        }
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to paste");
        }
        for (Line l : lines) {
            l.period().addOpening(l.person().getId(), l.amount());
            audit.recordChange("OPENING_SET sheet=" + sheetId + " by=" + user + " name=" + l.person().getName()
                    + " period=" + l.period().getName() + " amount=" + l.amount().toPlainString());
        }
        periods.saveAllAndFlush(sheetPeriods);
        return new Result(lines.size());
    }

    private Line parse(String sheetId, List<Period> sheetPeriods, int number, String raw) {
        String[] f = raw.split(",", -1);
        if (f.length != 3) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "line " + number + " needs a name, a period and an amount");
        }
        String name = f[0].strip();
        String periodName = f[1].strip();
        String amountText = f[2].strip();
        if (!AMOUNT.matcher(amountText).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "line " + number + " needs an amount of two decimals, 0.00 or more");
        }
        if (name.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "line " + number + " needs a name");
        }
        Person person = people.findByNameOrAlias(sheetId, name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "line " + number + ": no such person"));
        Period period = sheetPeriods.stream().filter(p -> p.getName().equalsIgnoreCase(periodName)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "line " + number + ": no such period"));
        return new Line(person, period, new BigDecimal(amountText));
    }
}
