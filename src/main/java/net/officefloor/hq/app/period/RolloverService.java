package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.sheet.Sheet;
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
 * a person whose due-total is n/a, or with nothing open, carries nothing and gets no line; a year already rolled over, and not
 * undone, carries nothing again),
 * and ROLLOVER is audited; then every period of the old year still open is soft-closed, in start-date
 * order, as a soft close would (PERIOD_SOFT_CLOSED). A period belongs to the fiscal year its from-date falls in. Refused when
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
    private final LastRolloverRepository lastRollovers;
    private final ClaimRepository claims;

    public RolloverService(PeriodRepository periods, PeriodService periodService, PersonRepository people,
            SheetService sheets, RoleService roles, RollupService rollup, Audit audit,
            LastRolloverRepository lastRollovers, ClaimRepository claims) {
        this.lastRollovers = lastRollovers;
        this.claims = claims;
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
        Sheet sheet = sheets.lock(sheetId, user);
        int startMonth = sheet.getFiscalStartMonth();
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

        Set<Long> before = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream().map(Period::getId)
                .collect(Collectors.toSet());
        int made = periodService.generateFiscalYear(sheetId, user, year + 1);
        LastRollover last = lastRollovers.findById(sheetId).orElseGet(() -> new LastRollover(sheetId));
        // A year already rolled over (and not undone) has had its balances carried: not again.
        boolean carry = !last.getRolledYears().contains(year);
        last.reset(user, sheets.today(sheetId), year);
        last.getRolledYears().add(year);
        periods.findBySheetIdOrderByFromDateAsc(sheetId).stream().map(Period::getId)
                .filter(id -> !before.contains(id)).forEach(last.getPeriodIds()::add);

        Optional<Period> first = periodService.periodOf(sheetId, newFirst);
        if (carry && first.isPresent()) {
            Period target = first.get();
            // A person whose due-total is n/a (no rate to figure it by) has no figure to carry.
            Map<Long, RollupService.Figures> figures = rollup.snapshot(sheetId).people();
            for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
                RollupService.Figures f = figures.get(person.getId());
                if (f != null && f.due() == null) {
                    continue;
                }
                BigDecimal amount = open.getOrDefault(person.getId(), BigDecimal.ZERO).setScale(2);
                if (amount.signum() == 0) {
                    continue; // nothing open to carry: no opening, no line
                }
                target.addOpening(person.getId(), amount);
                last.getOpenings().merge(person.getId(), amount, BigDecimal::add);
                last.setOpeningPeriodId(target.getId());
                audit.recordOnCommit("OPENING_SET sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                        + " period=" + target.getName() + " amount=" + amount.toPlainString());
            }
            periods.saveAndFlush(target);
        }
        lastRollovers.saveAndFlush(last);
        audit.recordOnCommit("ROLLOVER sheet=" + sheetId + " by=" + user + " fy=FY" + year + " periods=" + made);
        // Every period of the old year still open is soft-closed, in start-date order, as a soft close would.
        for (Period period : periods.findAllById(old.stream().map(Period::getId).toList()).stream()
                .sorted(Comparator.comparing(Period::getFromDate)).toList()) {
            if (!period.isClosed() && !period.isSoftClosed()) {
                periodService.softFix(sheetId, user, period);
            }
        }
        return made;
    }

    /**
     * Undo the sheet's last rollover: the periods it generated are removed and the opening balances it
     * set are taken back; ROLLOVER_UNDONE is audited. Refused when the user is not the steward who
     * made it (403), or there is none to undo, the sheet's today has moved on from the day it was
     * made, or a claim now belongs to (is due by a day in) one of the periods it generated (409).
     */
    @Transactional
    public void undo(String sheetId, String user) {
        sheets.lock(sheetId, user);
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward may undo a rollover");
        }
        LastRollover last = lastRollovers.findById(sheetId).filter(LastRollover::isUndoable)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "There is no rollover to undo"));
        if (!last.getMadeBy().equals(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the steward who made it may undo it");
        }
        if (!last.getMadeOn().equals(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A rollover may only be undone on its own day");
        }
        List<Period> generated = periods.findAllById(last.getPeriodIds());
        List<Claim> all = claims.findBySheetIdOrderByListSeqDescIdDesc(sheetId);
        if (generated.stream().anyMatch(p -> all.stream().anyMatch(c -> c.getDueBy() != null && p.contains(c.getDueBy())))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim belongs to a period the rollover made");
        }
        Long target = last.getOpeningPeriodId();
        if (target != null && !last.getPeriodIds().contains(target)) {
            periods.findById(target).ifPresent(p -> {
                last.getOpenings().forEach((personId, amount) -> {
                    BigDecimal left = p.getPersonOpenings().getOrDefault(personId, BigDecimal.ZERO).subtract(amount);
                    if (left.signum() == 0) {
                        p.getPersonOpenings().remove(personId);
                    } else {
                        p.getPersonOpenings().put(personId, left.setScale(2));
                    }
                });
                periods.saveAndFlush(p);
            });
        }
        periods.deleteAll(generated);
        periods.flush();
        int year = last.getFiscalYear();
        last.clear();
        lastRollovers.saveAndFlush(last);
        audit.recordOnCommit("ROLLOVER_UNDONE sheet=" + sheetId + " by=" + user + " fy=FY" + year);
    }
}
