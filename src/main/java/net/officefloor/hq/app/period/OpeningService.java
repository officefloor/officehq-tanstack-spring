package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pasted opening balances: each non-blank line {@code name,period,amount} adds its amount to the
 * opening balance of the person (by name or alias) for the period (by name), both on the sheet
 * (matched ignoring case and surrounding spaces); the amount is 0.00 or more with at most two
 * decimals. Every line is checked before any is stored, so one bad line refuses the whole paste.
 */
@Service
public class OpeningService {

    /** At most 12 integer digits and 2 decimals, never negative. */
    private static final Pattern AMOUNT = Pattern.compile("\\d{1,12}(\\.\\d{1,2})?");

    private record Line(Person person, Period period, BigDecimal amount) {}

    private final PersonRepository people;
    private final PeriodRepository periods;
    private final SheetService sheets;
    private final Audit audit;

    public OpeningService(PersonRepository people, PeriodRepository periods, SheetService sheets, Audit audit) {
        this.people = people;
        this.periods = periods;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Adds each line's amount to its person's opening for its period; returns how many lines went through. */
    @Transactional
    public int paste(String sheetId, String user, String text) {
        sheets.lock(sheetId);
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\\R")) {
            if (!raw.isBlank()) {
                lines.add(parse(sheetId, raw));
            }
        }
        if (lines.isEmpty()) {
            throw new BadOpeningException("Nothing to paste");
        }
        for (Line line : lines) {
            line.period().addOpening(line.person().getId(), line.amount());
            audit.recordOnCommit("OPENING_SET sheet=" + sheetId + " by=" + user.strip()
                    + " name=" + line.person().getName() + " period=" + line.period().getName()
                    + " amount=" + line.amount().toPlainString());
        }
        periods.flush();
        return lines.size();
    }

    private Line parse(String sheetId, String raw) {
        String[] parts = raw.split(",", -1);
        if (parts.length != 3) {
            throw new BadOpeningException("A line needs a name, a period and an amount: " + raw);
        }
        String name = parts[0].strip();
        String periodName = parts[1].strip();
        String amountText = parts[2].strip();
        if (name.isEmpty()) {
            throw new BadOpeningException("A line has no name: " + raw);
        }
        Person person = people.findBySheetIdAndNameOrAlias(sheetId, name)
                .orElseThrow(() -> new BadOpeningException(name + " is not on the sheet"));
        Period period = periods.findBySheetIdAndNameIgnoreCase(sheetId, periodName).stream().findFirst()
                .orElseThrow(() -> new BadOpeningException("No period " + periodName + " on the sheet"));
        if (!AMOUNT.matcher(amountText).matches()) {
            throw new BadOpeningException("An amount must be 0.00 or more with at most two decimals: " + raw);
        }
        return new Line(person, period, new BigDecimal(amountText).setScale(2));
    }
}
