package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opening balances pasted as lines of name,period,amount: a person on the sheet (by name or alias), a
 * period on the sheet and an amount of 0.00 or more with two decimals. Every line is checked first;
 * any refusal refuses the whole paste and writes nothing. Each line then adds its amount to the
 * person's opening balance for the period, which is part of their carried figure for it.
 */
@Service
public class OpeningImportService {

    private static final Pattern AMOUNT = Pattern.compile("\\d{1,15}\\.\\d{2}");

    private record Line(Person person, Period period, BigDecimal amount) {
    }

    private final PeriodRepository periods;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;
    private final PeriodOpeningRepository openings;

    public OpeningImportService(PeriodRepository periods, PersonRepository people, SheetService sheets,
            ViewerGuard viewers, Audit audit, PeriodOpeningRepository openings) {
        this.openings = openings;
        this.periods = periods;
        this.people = people;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** Add each pasted line's amount to its person's opening balance for its period: how many lines went through. */
    /** The sheet's opening balances: by period id, each person's (by person id). */
    @Transactional(readOnly = true)
    public java.util.Map<Long, java.util.Map<Long, BigDecimal>> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        java.util.Map<Long, java.util.Map<Long, BigDecimal>> byPeriod = new java.util.TreeMap<>();
        List<Long> ids = periods.findBySheetIdOrderByFromAsc(sheetId).stream().map(Period::getId).toList();
        for (PeriodOpening o : openings.findByPeriodIdIn(ids)) {
            byPeriod.computeIfAbsent(o.getPeriodId(), k -> new java.util.TreeMap<>()).put(o.getPersonId(), o.getAmount());
        }
        return byPeriod;
    }

    @Transactional
    public int importOpenings(String sheetId, String user, String text) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId); // refuses a sheet never loaded
        List<Line> lines = new ArrayList<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n")) {
            if (raw.isBlank()) {
                continue;
            }
            lines.add(parse(sheetId, raw));
        }
        if (lines.isEmpty()) {
            throw new InvalidOpeningException("Nothing to import: give one line of name,period,amount per opening balance");
        }
        for (Line line : lines) {
            PeriodOpening.Key key = new PeriodOpening.Key(line.period().getId(), line.person().getId());
            PeriodOpening opening = openings.findById(key)
                    .orElseGet(() -> new PeriodOpening(line.period().getId(), line.person().getId()));
            opening.add(line.amount());
            openings.saveAndFlush(opening);
            audit.change("OPENING_SET", sheetId, user, "name=" + line.person().getName(),
                    "period=" + line.period().getName(), "amount=" + line.amount().toPlainString());
        }
        return lines.size();
    }

    private Line parse(String sheetId, String raw) {
        String[] f = raw.split(",", -1);
        if (f.length != 3 || f[0].isBlank() || f[1].isBlank()) {
            throw new InvalidOpeningException("Not name,period,amount: " + raw);
        }
        Person person = people.findBySheetIdAndNameOrAlias(sheetId, f[0])
                .orElseThrow(() -> new InvalidOpeningException("No one named " + f[0].trim() + " on the sheet"));
        Period period = periods.findBySheetIdAndNameKey(sheetId, Period.keyOf(f[1]))
                .orElseThrow(() -> new InvalidOpeningException("No period " + f[1].trim() + " on the sheet"));
        String amount = f[2].trim();
        if (!AMOUNT.matcher(amount).matches()) {
            throw new InvalidOpeningException("Not an amount of 0.00 or more with two decimals: " + f[2]);
        }
        return new Line(person, period, new BigDecimal(amount).setScale(2));
    }
}
