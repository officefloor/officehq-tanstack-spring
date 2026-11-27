package net.officefloor.hq.app.period;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Roll a fiscal year over: generate the next fiscal year's twelve periods exactly as the fiscal year
 * generator does, then add each person's open figure at the end of the old year's last period (the due
 * of their counting claims belonging to a period of the old year, OPEN or PENDING at that period's end)
 * to their opening balance for the new year's first period, each written as OPENING_SET (a person with
 * nothing open is left out), then write ROLLOVER. Refused unless the user acts as a steward, and when
 * the old year has no periods on the sheet.
 */
@Service
public class RolloverService {

    private final SheetService sheets;
    private final PeriodService periodService;
    private final PeriodRepository periods;
    private final PeriodOpeningRepository openings;
    private final PersonRepository people;
    private final RollupService rollup;
    private final AccessService access;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public RolloverService(SheetService sheets, PeriodService periodService, PeriodRepository periods,
            PeriodOpeningRepository openings, PersonRepository people, RollupService rollup, AccessService access,
            EntityManager entityManager, ApplicationEventPublisher events) {
        this.sheets = sheets;
        this.periodService = periodService;
        this.periods = periods;
        this.openings = openings;
        this.people = people;
        this.rollup = rollup;
        this.access = access;
        this.entityManager = entityManager;
        this.events = events;
    }

    /** Roll fiscal year FY{@code year} over; returns how many periods were made for the next year. */
    @Transactional
    public int rollover(String sheetId, int year, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (access.roleOf(sheetId, user) != Role.steward) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward may roll a year over");
        }
        String oldFy = "FY" + year;
        String newFy = "FY" + (year + 1);
        List<Period> old = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> oldFy.equals(sheet.fiscalYearOf(p.getFromDate()))).toList();
        if (old.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The year " + oldFy + " has no periods");
        }
        LocalDate end = old.stream().map(Period::getToDate).max(Comparator.naturalOrder()).orElseThrow();
        List<LocalDate[]> ranges = old.stream().map(p -> new LocalDate[] {p.getFromDate(), p.getToDate()}).toList();
        Map<Long, BigDecimal> open = rollup.personOpenAt(sheetId, end, ranges);

        int made = periodService.generateFiscalYear(sheetId, year + 1, user);

        Period first = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> newFy.equals(sheet.fiscalYearOf(p.getFromDate()))).findFirst().orElse(null);
        if (first != null) {
            for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
                BigDecimal amount = open.get(person.getId());
                if (amount == null || amount.signum() == 0) {
                    continue;
                }
                PeriodOpening opening = openings.findByPeriodIdAndPersonId(first.getId(), person.getId())
                        .orElseGet(() -> new PeriodOpening(sheetId, first.getId(), person.getId()));
                opening.add(amount);
                openings.saveAndFlush(opening);
                events.publishEvent(new AuditEvent("OPENING_SET", sheetId, user.strip(),
                        "name=" + person.getName(), "period=" + first.getName(),
                        "amount=" + amount.setScale(2).toPlainString()));
            }
        }
        events.publishEvent(new AuditEvent("ROLLOVER", sheetId, user.strip(), "fy=" + oldFy, "periods=" + made));
        return made;
    }
}
