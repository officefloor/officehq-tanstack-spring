package net.officefloor.hq.app.period;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Paste opening balances: lines of {@code name,period,amount} (a person on the sheet by name or alias,
 * a period on the sheet by name, an amount of 0.00 or more with at most two decimals), blank lines
 * skipped. Every line is checked first; one refused line refuses the paste and nothing is written.
 * Then each line, in order, adds its amount to the person's opening balance for the period (counted
 * into their carried figure for it) and writes OPENING_SET.
 */
@Service
public class OpeningImportService {

    /** One checked line. */
    record Line(Person person, Period period, BigDecimal amount) {
    }

    private final SheetService sheets;
    private final PersonService people;
    private final PeriodRepository periods;
    private final PeriodOpeningRepository openings;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public OpeningImportService(SheetService sheets, PersonService people, PeriodRepository periods,
            PeriodOpeningRepository openings, EntityManager entityManager, ApplicationEventPublisher events) {
        this.sheets = sheets;
        this.people = people;
        this.periods = periods;
        this.openings = openings;
        this.entityManager = entityManager;
        this.events = events;
    }

    /** Adds each line's amount, in order; returns how many lines went through. */
    @Transactional
    public int importOpenings(String sheetId, String text, String user) {
        Sheet sheet = sheets.get(sheetId);
        // Lock the sheet so a close cannot race the balances being added.
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        List<Line> lines = parse(sheetId, text);
        for (Line l : lines) {
            PeriodOpening opening = openings.findByPeriodIdAndPersonId(l.period().getId(), l.person().getId())
                    .orElseGet(() -> new PeriodOpening(sheetId, l.period().getId(), l.person().getId()));
            opening.add(l.amount());
            openings.saveAndFlush(opening);
            events.publishEvent(new AuditEvent("OPENING_SET", sheetId, user.strip(),
                    "name=" + l.person().getName(), "period=" + l.period().getName(),
                    "amount=" + l.amount().toPlainString()));
        }
        return lines.size();
    }

    private List<Line> parse(String sheetId, String text) {
        List<Line> lines = new ArrayList<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n|\\r")) {
            if (raw.isBlank()) {
                continue;
            }
            String[] f = raw.split(",", -1);
            if (f.length != 3) {
                throw refused("A line needs a name, a period and an amount");
            }
            String name = f[0].strip();
            Person person = name.isEmpty() ? null : people.findByNameOrAlias(sheetId, name).orElse(null);
            if (person == null) {
                throw refused("No such person: " + name);
            }
            String periodName = f[1].strip();
            Period period = periods.findBySheetIdAndNameIgnoreCase(sheetId, periodName).stream().findFirst()
                    .orElseThrow(() -> refused("No such period: " + periodName));
            String amount = f[2].strip();
            if (!amount.matches("\\d{1,12}(\\.\\d{1,2})?")) {
                throw refused("Invalid amount: " + amount);
            }
            lines.add(new Line(person, period, new BigDecimal(amount).setScale(2)));
        }
        if (lines.isEmpty()) {
            throw refused("Nothing to import");
        }
        return lines;
    }

    private static ResponseStatusException refused(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }
}
