package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Pasted opening balances: lines of name,period,amount — a person on the sheet by name or alias
 * (ignoring case), a period on the sheet by name, and an amount of at most two decimals, 0.00 or
 * more. Every line is checked first; any bad line refuses the whole paste, writing nothing. Each
 * line then adds its amount to the person's opening balance for the period, which counts in their
 * carried figure for it, audited as OPENING_SET in paste order. A closed period keeps the carried
 * figure fixed at closing; the opening counts again once it is reopened.
 */
@Service
public class OpeningImportService {

    private static final int MAX_INTEGER_DIGITS = 12;

    private record Line(Person person, Period period, BigDecimal amount) {
    }

    private final PersonRepository people;
    private final PeriodRepository periods;
    private final SheetService sheets;
    private final Audit audit;
    private final HistoryService history;

    public OpeningImportService(PersonRepository people, PeriodRepository periods, SheetService sheets, Audit audit,
            HistoryService history) {
        this.history = history;
        this.people = people;
        this.periods = periods;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Apply the pasted lines, all or none; how many went through. */
    @Transactional
    public int importOpenings(String sheetId, String user, String text) {
        sheets.lock(sheetId, user);
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\\r?\\n")) {
            if (!raw.isBlank()) {
                lines.add(parse(sheetId, raw));
            }
        }
        if (lines.isEmpty()) {
            throw refused("Nothing to import");
        }
        for (Line l : lines) {
            l.period().addOpening(l.person().getId(), l.amount());
            periods.save(l.period());
            audit.recordOnCommit("OPENING_SET sheet=" + sheetId + " by=" + user + " name=" + l.person().getName()
                    + " period=" + l.period().getName() + " amount=" + l.amount().toPlainString());
        }
        periods.flush();
        // Only the periods' openings changed, which fires no update callback: journal them here so
        // the sheet as of a date shows them.
        new LinkedHashSet<>(lines.stream().map(Line::period).toList()).forEach(history::recordChanged);
        return lines.size();
    }

    private Line parse(String sheetId, String raw) {
        String[] parts = raw.split(",", -1);
        if (parts.length != 3) {
            throw refused("A line needs a name, a period and an amount");
        }
        String name = parts[0].trim();
        String periodName = parts[1].trim();
        if (name.isEmpty() || periodName.isEmpty()) {
            throw refused("A line needs a name and a period");
        }
        Person person = people.findBySheetIdAndNameOrAlias(sheetId, name)
                .orElseThrow(() -> refused("No one named " + name + " is on the sheet"));
        Period period = periods.findBySheetIdAndName(sheetId, periodName)
                .orElseThrow(() -> refused("No period " + periodName + " is on the sheet"));
        return new Line(person, period, amount(parts[2].trim()));
    }

    private static BigDecimal amount(String text) {
        if (!text.matches("\\d+(\\.\\d{1,2})?")) {
            throw refused("Not an amount of at most two decimals, 0.00 or more: " + text);
        }
        BigDecimal amount = new BigDecimal(text).setScale(2);
        if (amount.precision() - amount.scale() > MAX_INTEGER_DIGITS) {
            throw refused("An amount is too large");
        }
        return amount;
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
