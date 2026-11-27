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
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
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
 * nothing open is left out; nothing is added when that first period was already on the sheet), then write
 * ROLLOVER, then soft-close every period of the old year still open, in from-date order (each writing
 * PERIOD_SOFT_CLOSED). The rollover is kept as the sheet's last, so {@link #undo} can take it back. Refused unless the user acts as a steward, and when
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
    private final RolloverRecordRepository records;
    private final PeriodPersonTotalRepository personTotals;
    private final PeriodPoolCutRepository poolCuts;
    private final ClaimRepository claims;

    public RolloverService(SheetService sheets, PeriodService periodService, PeriodRepository periods,
            PeriodOpeningRepository openings, PersonRepository people, RollupService rollup, AccessService access,
            EntityManager entityManager, ApplicationEventPublisher events, RolloverRecordRepository records,
            PeriodPersonTotalRepository personTotals, PeriodPoolCutRepository poolCuts, ClaimRepository claims) {
        this.records = records;
        this.personTotals = personTotals;
        this.poolCuts = poolCuts;
        this.claims = claims;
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

        java.util.Set<Long> before = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream().map(Period::getId)
                .collect(java.util.stream.Collectors.toSet());
        int made = periodService.generateFiscalYear(sheetId, year + 1, user);

        // Keep this rollover as the sheet's last, replacing the one before, so it can be undone.
        records.findBySheetId(sheetId).ifPresent(r -> {
            records.delete(r);
            records.flush();
        });
        RolloverRecord record = new RolloverRecord(sheetId, user.strip(), sheet.getToday(), oldFy);
        periods.findBySheetIdOrderByFromDateAsc(sheetId).stream().map(Period::getId)
                .filter(id -> !before.contains(id)).forEach(record.getPeriodIds()::add);

        Period first = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> newFy.equals(sheet.fiscalYearOf(p.getFromDate()))).findFirst().orElse(null);
        // Openings go only onto a first period this rollover made: rolling the same year over again (its
        // periods already there) carries nothing twice, and an undo takes back exactly what was set.
        if (first != null && record.getPeriodIds().contains(first.getId())) {
            for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
                BigDecimal amount = open.get(person.getId());
                if (amount == null || amount.signum() == 0) {
                    continue;
                }
                PeriodOpening opening = openings.findByPeriodIdAndPersonId(first.getId(), person.getId())
                        .orElseGet(() -> new PeriodOpening(sheetId, first.getId(), person.getId()));
                opening.add(amount);
                openings.saveAndFlush(opening);
                record.getOpenings().add(new RolloverRecord.OpeningSet(first.getId(), person.getId(), amount.setScale(2)));
                events.publishEvent(new AuditEvent("OPENING_SET", sheetId, user.strip(),
                        "name=" + person.getName(), "period=" + first.getName(),
                        "amount=" + amount.setScale(2).toPlainString()));
            }
        }
        records.saveAndFlush(record);
        events.publishEvent(new AuditEvent("ROLLOVER", sheetId, user.strip(), "fy=" + oldFy, "periods=" + made));
        // Then soft-close every period of the old year still open, as a soft close would.
        periodService.softCloseOpen(sheetId, old, user);
        return made;
    }

    /**
     * Undo the sheet's last rollover: remove the periods it generated and take back the opening balances
     * it set, then write ROLLOVER_UNDONE. Refused when there is no rollover to undo, the sheet's today has
     * moved on from the day it was made, the user is not the steward who made it, or a claim (in any
     * status) belongs to one of the periods it generated (a claim belongs to the period of its due-by).
     * Returns the old fiscal year it rolled over.
     */
    @Transactional
    public String undo(String sheetId, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        String who = user.strip();
        if (access.roleOf(sheetId, user) != Role.steward) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward may undo a rollover");
        }
        RolloverRecord record = records.findBySheetId(sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "No rollover to undo"));
        if (!record.getMadeBy().equals(who)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the steward who rolled over may undo it");
        }
        if (!java.util.Objects.equals(record.getMadeOn(), sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A rollover can only be undone on the day it was made");
        }
        List<Period> generated = periods.findAllById(record.getPeriodIds());
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            LocalDate day = claim.getDueBy() != null ? claim.getDueBy() : claim.getDate();
            if (day != null && generated.stream().anyMatch(p -> p.contains(day))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim belongs to a period the rollover made");
            }
        }
        for (RolloverRecord.OpeningSet set : record.getOpenings()) {
            openings.findByPeriodIdAndPersonId(set.getPeriodId(), set.getPersonId()).ifPresent(opening -> {
                opening.add(set.getAmount().negate());
                if (opening.getAmount().signum() == 0) {
                    openings.delete(opening);
                } else {
                    openings.save(opening);
                }
            });
        }
        openings.flush();
        for (Period period : generated) {
            openings.findByPeriodId(period.getId()).forEach(openings::delete);
            openings.flush();
            personTotals.deleteByPeriodId(period.getId());
            poolCuts.deleteByPeriodId(period.getId());
            periods.delete(period);
        }
        periods.flush();
        records.delete(record);
        records.flush();
        events.publishEvent(new AuditEvent("ROLLOVER_UNDONE", sheetId, who, "fy=" + record.getFy()));
        return record.getFy();
    }
}
