package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The opening balances paste: each line {@code name,period,amount} (blank lines are skipped) names a
 * person on the sheet (by name or alias), a period on the sheet and an amount of two decimals, 0.00
 * or more. Every line is checked first; if any is refused nothing changes and nothing is written.
 * Each line then adds its amount to the person's opening balance for the period, and so to their
 * carried figure for it, written as OPENING_SET.
 */
@Service
public class OpeningService {

    private record Line(Person person, Period period, BigDecimal amount) {
    }

    /** What a paste did: how many lines went through. */
    public record Result(int set) {
    }

    private final PeriodRepository periods;
    private final PersonRepository people;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final Audit audit;

    public OpeningService(PeriodRepository periods, PersonRepository people, SheetService sheets,
            SheetRepository sheetRows, Audit audit) {
        this.periods = periods;
        this.people = people;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /** Add each pasted line's amount to the person's opening balance for the period. */
    @Transactional
    public Result paste(String sheetId, String text, String by) {
        sheets.load(sheetId);
        sheetRows.findForUpdate(sheetId).orElseThrow();
        List<Period> sheetPeriods = periods.findBySheetIdOrderByFromDateAsc(sheetId);
        List<Line> lines = new ArrayList<>();
        int n = 0;
        for (String raw : text.split("\\r?\\n")) {
            final int at = ++n;
            if (raw.isBlank()) {
                continue;
            }
            String[] parts = raw.split(",", -1);
            if (parts.length != 3) {
                throw refused(at, "a line is name,period,amount");
            }
            String name = parts[0].trim();
            String periodName = parts[1].trim();
            String amount = parts[2].trim();
            if (name.isEmpty()) {
                throw refused(at, "a name is needed");
            }
            Person person = people.findBySheetIdAndNameOrAlias(sheetId, name)
                    .orElseThrow(() -> refused(at, name + " is not a person on the sheet"));
            Period period = sheetPeriods.stream()
                    .filter(p -> p.getName().toLowerCase(Locale.ROOT).equals(periodName.toLowerCase(Locale.ROOT)))
                    .findFirst().orElseThrow(() -> refused(at, periodName + " is not a period on the sheet"));
            if (!amount.matches("\\d{1,15}\\.\\d{2}")) {
                throw refused(at, "the amount must have two decimals, 0.00 or more");
            }
            lines.add(new Line(person, period, new BigDecimal(amount)));
        }
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to paste");
        }
        for (Line l : lines) {
            l.period().addOpening(l.person().getId(), l.amount());
            audit.change("OPENING_SET", sheetId, by, "name", l.person().getName(), "period", l.period().getName(),
                    "amount", l.amount().toPlainString());
        }
        periods.saveAllAndFlush(lines.stream().map(Line::period).distinct().toList());
        return new Result(lines.size());
    }

    private static ResponseStatusException refused(int line, String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "line " + line + ": " + why);
    }
}
