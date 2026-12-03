package net.officefloor.hq.app.periods;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Opening balances: each non-blank pasted line is name,period,amount — a person on the sheet by name
 * or alias, a period on the sheet by name, and an amount of two decimals, 0.00 or more. Every line is
 * checked first; any refusal (a bad line, or no lines at all) adds nothing. Otherwise each line adds
 * its amount to the person's carried figure for that period, in order, writing OPENING_SET, as one
 * change. A closed or soft-closed period keeps the carried figure fixed when it was closed; what is
 * added since counts once it is reopened (or fixed afresh).
 */
@Service
public class OpeningService {

    private static final Pattern AMOUNT = Pattern.compile("\\d+\\.\\d{2}");

    private final OpeningBalanceRepository openings;
    private final PeriodRepository periods;
    private final PersonService people;
    private final Audit audit;

    public OpeningService(OpeningBalanceRepository openings, PeriodRepository periods, PersonService people,
            Audit audit) {
        this.openings = openings;
        this.periods = periods;
        this.people = people;
        this.audit = audit;
    }

    private record Line(Person person, Period period, BigDecimal amount) {
    }

    /** Adds each line's opening balance, in order; returns how many lines went through. */
    @Transactional
    public int importOpenings(String sheetId, String user, String text) {
        List<Line> lines = parse(sheetId, text == null ? "" : text);
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no opening balances to paste");
        }
        for (Line line : lines) {
            openings.save(new OpeningBalance(sheetId, line.period().getId(), line.person().getId(), line.amount()));
            audit.recordOnCommit("OPENING_SET sheet=" + sheetId + " by=" + user + " name=" + line.person().getName()
                    + " period=" + line.period().getName() + " amount=" + line.amount().toPlainString());
        }
        openings.flush();
        return lines.size();
    }

    private List<Line> parse(String sheetId, String text) {
        List<Line> lines = new ArrayList<>();
        int n = 0;
        for (String raw : text.split("\\r?\\n")) {
            n++;
            if (raw.isBlank()) {
                continue;
            }
            final int at = n;
            String[] f = raw.split(",", -1);
            if (f.length != 3) {
                throw refused(at, "expected name,period,amount");
            }
            Person person = people.findByNameOrAlias(sheetId, f[0])
                    .orElseThrow(() -> refused(at, "no one named " + f[0].strip() + " on the sheet"));
            Period period = periods.findBySheetIdAndName(sheetId, f[1].strip())
                    .orElseThrow(() -> refused(at, "no period " + f[1].strip() + " on the sheet"));
            String amount = f[2].strip();
            if (!AMOUNT.matcher(amount).matches()) {
                throw refused(at, "not an amount of two decimals, 0.00 or more: " + amount);
            }
            lines.add(new Line(person, period, new BigDecimal(amount)));
        }
        return lines;
    }

    private static ResponseStatusException refused(int line, String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "line " + line + ": " + why);
    }
}
