package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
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
 *  figure is 0.00 skipped); then ROLLOVER is written. Refused when the old year has no periods,
 *  for anyone but a steward, or for a bad year; a refusal writes nothing. */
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

    public RolloverService(SheetService sheets, RoleService roles, PeriodService periodService,
            PeriodRepository periods, PersonRepository people, RollupService rollup, Audit audit) {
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
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            BigDecimal amount = open.get(person.getId());
            if (amount == null || amount.signum() == 0) {
                continue;
            }
            first.addOpening(person.getId(), amount);
            audit.recordChange("OPENING_SET sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                    + " period=" + first.getName() + " amount=" + amount.setScale(2).toPlainString());
        }
        periods.saveAndFlush(first);
        audit.recordChange("ROLLOVER sheet=" + sheetId + " by=" + user
                + String.format(" fy=FY%04d", year) + " periods=" + made.size());
        return new Result(made.size());
    }
}
