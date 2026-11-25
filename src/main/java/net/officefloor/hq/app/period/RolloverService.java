package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.pool.PoolCutFreezer;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The year-end rollover: a steward rolls fiscal year FY{@code year} over into the next. The next
 *  fiscal year's twelve periods are generated exactly as the fiscal year generator does; then each
 *  person's open figure at the end of the old year's last period (the due of their claims that
 *  count, belonging to a period of the old year, OPEN or PENDING at that period's end) is added to
 *  their opening balance for the new year's first period (an OPENING_SET line each, a person whose
 *  figure is 0.00 skipped; none when the rollover generated no period, the year having been rolled
 *  over already); then ROLLOVER is written; then every period of the old year still open is
 *  soft-closed in start-date order, as a soft close would (PERIOD_SOFT_CLOSED each). Refused when the old year has no periods,
 *  for anyone but a steward, or for a bad year; a refusal writes nothing.
 *
 *  <p>The sheet's last rollover is kept ({@link RolloverRecord}) so the steward who made it can undo
 *  it on the same sheet-today: the periods it generated are removed and the opening balances it set
 *  are taken back, then ROLLOVER_UNDONE is written. Refused when there is no rollover left to undo,
 *  for anyone but the steward who made it, on a later sheet-today, or when a claim (in any status)
 *  now belongs to one of the generated periods. */
@Service
public class RolloverService {

    /** How many periods were made. */
    public record Result(int made) {}

    private final SheetService sheets;
    private final RoleService roles;
    private final PeriodService periodService;
    private final PeriodRepository periods;
    private final PersonRepository people;
    private final RollupService rollup;
    private final Audit audit;
    private final RolloverRecordRepository records;
    private final ClaimRepository claims;
    private final PoolCutFreezer cuts;

    public RolloverService(SheetService sheets, RoleService roles, PeriodService periodService,
            PeriodRepository periods, PersonRepository people, RollupService rollup, Audit audit,
            RolloverRecordRepository records, ClaimRepository claims, PoolCutFreezer cuts) {
        this.records = records;
        this.claims = claims;
        this.cuts = cuts;
        this.sheets = sheets;
        this.roles = roles;
        this.periodService = periodService;
        this.periods = periods;
        this.people = people;
        this.rollup = rollup;
        this.audit = audit;
    }

    @Transactional
    public Result rollover(String sheetId, String user, int year) {
        Sheet sheet = sheets.lock(sheetId, user);
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may roll the year over");
        }
        if (year < 1 || year > 9997) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a year is a year like 2026");
        }
        int startMonth = sheet.getFiscalStartMonth();
        List<Period> old = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> Sheet.fiscalYearOf(p.getFromDate(), startMonth) == year).toList();
        if (old.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    String.format("fiscal year FY%04d has no periods", year));
        }
        Period last = old.stream().max(Comparator.comparing(Period::getToDate)).orElseThrow();
        Map<Long, BigDecimal> open = rollup.carriedByPerson(sheetId, last.getToDate(),
                dueBy -> old.stream().anyMatch(p -> p.contains(dueBy)));

        List<Period> made = periodService.generateFiscalYear(sheetId, user, year + 1);

        LocalDate newFirst = LocalDate.of(year + 1, startMonth, 1);
        Period first = periods.periodOn(sheetId, newFirst).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.CONFLICT, "no period holds the first day of the new fiscal year"));
        Map<Long, BigDecimal> set = new LinkedHashMap<>();
        // A rollover that generates nothing (the year was rolled over already) carries nothing again.
        for (Person person : made.isEmpty() ? List.<Person>of() : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            BigDecimal amount = open.get(person.getId());
            if (amount == null || amount.signum() == 0) {
                continue;
            }
            first.addOpening(person.getId(), amount);
            set.merge(person.getId(), amount.setScale(2), BigDecimal::add);
            audit.recordChange("OPENING_SET sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                    + " period=" + first.getName() + " amount=" + amount.setScale(2).toPlainString());
        }
        periods.saveAndFlush(first);
        records.save(new RolloverRecord(sheetId, user, sheet.getToday(), year,
                made.stream().map(Period::getId).toList(), first.getId(), set));
        audit.recordChange("ROLLOVER sheet=" + sheetId + " by=" + user
                + String.format(" fy=FY%04d", year) + " periods=" + made.size());
        // Every period of the old year still open is soft-closed, in start-date order.
        for (Period p : old) {
            if (!p.isFixed()) {
                periodService.softCloseNow(sheetId, user, p);
            }
        }
        return new Result(made.size());
    }

    /** Undoes the sheet's last rollover (see the class comment). */
    @Transactional
    public void undo(String sheetId, String user) {
        Sheet sheet = sheets.lock(sheetId, user);
        RolloverRecord record = records.findById(sheetId).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.CONFLICT, "there is no rollover to undo"));
        if (!record.getMadeBy().equals(user) || !roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "only the steward who made the rollover may undo it");
        }
        if (!record.getMadeOn().equals(sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a rollover may be undone only on the day it was made");
        }
        List<Period> made = periods.findAllById(record.getPeriodIds());
        for (Period p : made) {
            if (claims.existsBySheetIdAndDueByBetween(sheetId, p.getFromDate(), p.getToDate())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "a claim belongs to period " + p.getName() + " the rollover generated");
            }
        }
        if (record.getFirstPeriodId() != null) {
            periods.findById(record.getFirstPeriodId()).ifPresent(first -> {
                Map<Long, BigDecimal> opening = first.getPersonOpening();
                record.getOpenings().forEach((personId, amount) -> {
                    BigDecimal left = opening.getOrDefault(personId, BigDecimal.ZERO.setScale(2)).subtract(amount);
                    if (left.signum() == 0) {
                        opening.remove(personId);
                    } else {
                        opening.put(personId, left.setScale(2));
                    }
                });
                periods.saveAndFlush(first);
            });
        }
        for (Period p : made) {
            cuts.clear(p.getId());
        }
        periods.deleteAll(made);
        periods.flush();
        records.delete(record);
        audit.recordChange("ROLLOVER_UNDONE sheet=" + sheetId + " by=" + user
                + String.format(" fy=FY%04d", record.getFy()));
    }
}
