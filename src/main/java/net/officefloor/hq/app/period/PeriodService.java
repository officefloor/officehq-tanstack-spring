package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's periods: lists them, adds one and closes one. A period's name is unique on the sheet
 * (ignoring case and surrounding spaces), its from-date is on or before its to-date, and it
 * overlaps no other period on the sheet.
 */
@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final Audit audit;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final ClaimService claimService;
    private final RoleService roles;

    public PeriodService(PeriodRepository periods, SheetService sheets, Audit audit, ClaimRepository claims,
                         PersonRepository people, ClaimService claimService, RoleService roles) {
        this.roles = roles;
        this.periods = periods;
        this.sheets = sheets;
        this.audit = audit;
        this.claims = claims;
        this.people = people;
        this.claimService = claimService;
    }

    /**
     * Closes a period, fixing its due-total as it stands now: the figures (as they are now) of the
     * claims dated inside it that counted by the status each had at the end of the period's last day
     * (by its status log; a claim added after then does not count), and each person's share of it. Closing a closed period is refused.
     */
    @Transactional
    public Period close(String sheetId, String user, Long id) {
        // Locked, so no claim changes while the total is taken.
        sheets.lock(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PeriodNotFoundException(sheetId, id));
        roles.requireAllowed(sheetId, user, "close");
        if (period.isClosed()) {
            throw new ClosedPeriodException("The period '" + period.getName() + "' is already closed");
        }
        closeNow(sheetId, user, period, "");
        return period;
    }

    /**
     * Closes, as a close by hand would, every open period whose to-date plus the sheet's grace days
     * is before its today, in order of their to-dates, each recorded with auto=yes. No grace days: none.
     */
    @Transactional
    public void autoClose(String sheetId, String user) {
        sheets.lock(sheetId);
        Integer grace = sheets.get(sheetId).getGraceDays();
        if (grace == null) return;
        LocalDate today = sheets.today(sheetId);
        List<Period> due = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> !p.isClosed() && p.getTo().plusDays(grace).isBefore(today))
                .sorted(java.util.Comparator.comparing(Period::getTo))
                .toList();
        for (Period p : due) {
            closeNow(sheetId, user, p, " auto=yes");
        }
    }

    /** Fixes an open period's due-total as it stands now, and records it (with the suffix at its end). */
    private void closeNow(String sheetId, String user, Period period, String suffix) {
        LocalDate today = sheets.today(sheetId);
        Map<Long, Person> byId = new HashMap<>();
        Map<Long, BigDecimal> perPerson = new HashMap<>();
        for (Person p : people.findBySheetIdOrderByIdAsc(sheetId)) {
            byId.put(p.getId(), p);
            perPerson.put(p.getId(), BigDecimal.ZERO.setScale(2));
        }
        // Each claim's status at the end of the period's last day, as its status log records it.
        Map<Long, ClaimStatus> atEnd = new HashMap<>();
        for (ClaimLogEntry e : claimService.sheetLog(sheetId)) {
            if (!e.getOn().isAfter(period.getTo())) {
                atEnd.put(e.getClaimId(), e.getStatus());
            }
        }
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Claim c : claims.findBySheetIdOrderByListedDescIdDesc(sheetId)) {
            Person person = byId.get(c.getPersonId());
            if (person == null || !period.contains(c.getDate())
                    || !c.countsAs(atEnd.get(c.getId()), person, today)) {
                continue;
            }
            BigDecimal figure = claimService.due(c, person);
            if (figure != null) {
                total = total.add(figure);
                perPerson.merge(person.getId(), figure, BigDecimal::add);
            }
        }
        period.close(total, perPerson);
        periods.flush();
        audit.recordOnCommit("PERIOD_CLOSED sheet=" + sheetId + " by=" + user.strip()
                + " period=" + period.getName() + " total=" + total.toPlainString() + suffix);
    }

    /**
     * Reopens a closed period, by a steward only: its due-total is live again. Anyone else, or
     * reopening a period that is not closed, is refused.
     */
    @Transactional
    public Period reopen(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PeriodNotFoundException(sheetId, id));
        roles.requireAllowed(sheetId, user, "reopen");
        if (!period.isClosed()) {
            throw new OpenPeriodException("The period '" + period.getName() + "' is not closed");
        }
        period.reopen();
        periods.flush();
        audit.recordOnCommit("PERIOD_REOPENED sheet=" + sheetId + " by=" + user.strip()
                + " period=" + period.getName());
        return period;
    }

    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        sheets.get(sheetId);
        return periods.findBySheetIdOrderByFromAsc(sheetId);
    }

    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        // Locked, so two periods added at once are checked against each other.
        sheets.lock(sheetId);
        String trimmed = name.strip();
        if (from.isAfter(to)) {
            throw new BadPeriodException("A period's from-date must be on or before its to-date");
        }
        if (!periods.findBySheetIdAndNameIgnoreCase(sheetId, trimmed).isEmpty()) {
            throw new BadPeriodException("The period name '" + trimmed + "' is already in use on sheet " + sheetId);
        }
        if (periods.findBySheetIdOrderByFromAsc(sheetId).stream().anyMatch(p -> p.overlaps(from, to))) {
            throw new BadPeriodException("The period overlaps another on sheet " + sheetId);
        }
        Period period = periods.saveAndFlush(new Period(sheetId, trimmed, from, to));
        audit.recordOnCommit("PERIOD_ADDED sheet=" + sheetId + " by=" + user.strip()
                + " period=" + period.getName() + " from=" + period.getFrom() + " to=" + period.getTo());
        return period;
    }
}
