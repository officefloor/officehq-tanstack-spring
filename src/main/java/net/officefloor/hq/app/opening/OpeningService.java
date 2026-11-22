package net.officefloor.hq.app.opening;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opening balances: pasted lines of {@code name,period,amount} (a person on the sheet by name or
 * alias, a period on the sheet by name, an amount of two decimals, 0.00 or more; blank lines are
 * skipped). Every line is checked first: any refused line refuses the whole paste and nothing is
 * written. Each line adds its amount to the person's carried figure for that period, writing
 * OPENING_SET. A closed or soft-closed period keeps the carried figure fixed when it closed.
 */
@Service
public class OpeningService {

    private static final Pattern AMOUNT = Pattern.compile("\\d{1,13}\\.\\d{2}");

    private record Line(Person person, Period period, BigDecimal amount) {
    }

    private final OpeningBalanceRepository openings;
    private final PersonService people;
    private final PeriodService periods;
    private final SheetService sheets;
    private final Audit audit;

    public OpeningService(OpeningBalanceRepository openings, PersonService people, PeriodService periods,
            SheetService sheets, Audit audit) {
        this.openings = openings;
        this.people = people;
        this.periods = periods;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Adds every line's amount to its person's carried figure for its period; how many lines went through. */
    @Transactional
    public int paste(String sheet, String user, String text) {
        sheets.today(sheet); // refuses an unknown sheet
        List<Line> lines = parse(sheet, text);
        for (Line l : lines) {
            openings.save(new OpeningBalance(sheet, l.period().getId(), l.person().getId(), l.amount()));
            audit.recordOnCommit("OPENING_SET sheet=" + sheet + " by=" + user.strip() + " name="
                    + l.person().getName() + " period=" + l.period().getName() + " amount=" + l.amount());
        }
        openings.flush();
        return lines.size();
    }

    /** Adds the amount to the person's carried figure for the period, writing OPENING_SET; the balance's id. */
    @Transactional
    public Long add(String sheet, String user, Person person, Period period, BigDecimal amount) {
        OpeningBalance saved = openings.saveAndFlush(new OpeningBalance(sheet, period.getId(), person.getId(), amount));
        audit.recordOnCommit("OPENING_SET sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " period=" + period.getName() + " amount=" + amount.setScale(2).toPlainString());
        return saved.getId();
    }

    /** Takes the opening balances back (removes them); writes nothing to the audit file. */
    @Transactional
    public void remove(String sheet, java.util.Collection<Long> ids) {
        openings.deleteAllByIdInBatch(openings.findAllById(ids).stream()
                .filter(o -> sheet.equals(o.getSheetId())).map(OpeningBalance::getId).toList());
    }

    /** Whether the sheet has an opening balance on any of the periods other than the ones listed. */
    @Transactional(readOnly = true)
    public boolean anyOnPeriodsBesides(String sheet, java.util.Collection<Long> periodIds,
            java.util.Collection<Long> besides) {
        return openings.findBySheetId(sheet).stream()
                .anyMatch(o -> periodIds.contains(o.getPeriodId()) && !besides.contains(o.getId()));
    }

    /** The opening balances on the sheet added up: by person id, then by period id. */
    @Transactional(readOnly = true)
    public Map<Long, Map<Long, BigDecimal>> totals(String sheet) {
        Map<Long, Map<Long, BigDecimal>> out = new HashMap<>();
        for (OpeningBalance o : openings.findBySheetId(sheet)) {
            out.computeIfAbsent(o.getPersonId(), k -> new HashMap<>()).merge(o.getPeriodId(), o.getAmount(),
                    BigDecimal::add);
        }
        return out;
    }

    /** Moves a person's opening balances to another person (when they are merged). */
    @Transactional
    public void move(String sheet, Long from, Long into) {
        for (OpeningBalance o : openings.findBySheetIdAndPersonId(sheet, from)) {
            o.setPersonId(into);
        }
    }

    private List<Line> parse(String sheet, String text) {
        List<Line> lines = new ArrayList<>();
        List<Period> sheetPeriods = periods.list(sheet);
        String[] all = (text == null ? "" : text).split("\\r?\\n");
        for (int i = 0; i < all.length; i++) {
            int n = i + 1;
            String raw = all[i];
            if (raw.isBlank()) {
                continue;
            }
            String[] f = raw.split(",", -1);
            if (f.length != 3) {
                throw new OpeningRefusedException("Line " + n + " must read name,period,amount");
            }
            String name = f[0].strip();
            Person person = name.isEmpty() ? null : people.findByNameOrAlias(sheet, name).orElse(null);
            if (person == null) {
                throw new OpeningRefusedException("Line " + n + " names no person on the sheet");
            }
            String periodName = f[1].strip();
            Period period = sheetPeriods.stream().filter(p -> p.getName().equals(periodName)).findFirst()
                    .orElseThrow(() -> new OpeningRefusedException("Line " + n + " names no period on the sheet"));
            String a = f[2].strip();
            if (!AMOUNT.matcher(a).matches()) {
                throw new OpeningRefusedException("Line " + n + " needs an amount of two decimals, 0.00 or more");
            }
            lines.add(new Line(person, period, new BigDecimal(a)));
        }
        if (lines.isEmpty()) {
            throw new OpeningRefusedException("Paste at least one line");
        }
        return lines;
    }
}
