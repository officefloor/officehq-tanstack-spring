package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Year-end rollover: a steward rolls fiscal year FY{@code year} over. The next fiscal year's twelve
 * monthly periods are generated exactly as {@link PeriodService#generateFiscalYear} does; then each
 * person's open figure at the end of the old year's last period — the due of their claims that
 * count whose period is one of the old year's, OPEN or PENDING at that period's end — is added to
 * their opening balance for the new year's first period (audited as OPENING_SET, in people order;
 * a person whose due-total is n/a carries nothing and gets no line),
 * and ROLLOVER is audited. A period belongs to the fiscal year its from-date falls in. Refused when
 * the user is not a steward (403) or the old year has no periods (409).
 */
@Service
public class RolloverService {

    private final PeriodRepository periods;
    private final PeriodService periodService;
    private final PersonRepository people;
    private final SheetService sheets;
    private final RoleService roles;
    private final RollupService rollup;
    private final Audit audit;

    public RolloverService(PeriodRepository periods, PeriodService periodService, PersonRepository people,
            SheetService sheets, RoleService roles, RollupService rollup, Audit audit) {
        this.periods = periods;
        this.periodService = periodService;
        this.people = people;
        this.sheets = sheets;
        this.roles = roles;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** Roll fiscal year FY{@code year} over; how many periods were made. */
    @Transactional
    public int rollover(String sheetId, String user, int year) {
        int startMonth = sheets.lock(sheetId, user).getFiscalStartMonth();
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward may roll the year over");
        }
        LocalDate oldFirst = LocalDate.of(year, startMonth, 1);
        LocalDate newFirst = oldFirst.plusMonths(12);
        List<Period> old = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> !p.getFromDate().isBefore(oldFirst) && p.getFromDate().isBefore(newFirst))
                .toList();
        if (old.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That year has no periods");
        }
        LocalDate lastEnd = old.stream().map(Period::getToDate).max(Comparator.naturalOrder()).orElseThrow();
        // Claims whose period is one of the old year's, open at the end of its last period.
        Map<Long, BigDecimal> open = rollup.carriedByPerson(sheetId, lastEnd.plusDays(1), lastEnd,
                day -> old.stream().filter(p -> p.contains(day)).findFirst().map(Period::getToDate));

        int made = periodService.generateFiscalYear(sheetId, user, year + 1);

        Optional<Period> first = periodService.periodOf(sheetId, newFirst);
        if (first.isPresent()) {
            Period target = first.get();
            // A person whose due-total is n/a (no rate to figure it by) has no figure to carry.
            Map<Long, RollupService.Figures> figures = rollup.snapshot(sheetId).people();
            for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
                RollupService.Figures f = figures.get(person.getId());
                if (f != null && f.due() == null) {
                    continue;
                }
                BigDecimal amount = open.getOrDefault(person.getId(), BigDecimal.ZERO).setScale(2);
                target.addOpening(person.getId(), amount);
                audit.recordOnCommit("OPENING_SET sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                        + " period=" + target.getName() + " amount=" + amount.toPlainString());
            }
            periods.saveAndFlush(target);
        }
        audit.recordOnCommit("ROLLOVER sheet=" + sheetId + " by=" + user + " fy=FY" + year + " periods=" + made);
        return made;
    }
}
