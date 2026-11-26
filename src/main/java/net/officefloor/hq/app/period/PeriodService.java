package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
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
import net.officefloor.hq.app.pool.PoolService;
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
    private final PoolService poolService;
    private final RolloverRepository rollovers;

    public PeriodService(PeriodRepository periods, SheetService sheets, Audit audit, ClaimRepository claims,
                         PersonRepository people, ClaimService claimService, RoleService roles,
                         PoolService poolService, RolloverRepository rollovers) {
        this.rollovers = rollovers;
        this.poolService = poolService;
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
     * claims due by a date inside it that counted by the status each had at the end of the period's last day
     * (by its status log; a claim added after then does not count), and each person's share of it.
     * A soft-closed period may be closed, fixing its figures afresh. Closing a closed period is refused.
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
                .filter(p -> !p.isFixed() && p.getTo().plusDays(grace).isBefore(today))
                .sorted(java.util.Comparator.comparing(Period::getTo))
                .toList();
        for (Period p : due) {
            closeNow(sheetId, user, p, " auto=yes");
        }
    }

    /**
     * Soft-closes an open period: fixes its due-total and each person's figure for it as a close
     * would (pool members' cuts too), while claims dated inside it can still be added and changed. Refused to a role the
     * permissions do not allow to close, and for a period already closed or soft-closed.
     */
    @Transactional
    public Period softClose(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PeriodNotFoundException(sheetId, id));
        roles.requireAllowed(sheetId, user, "close");
        if (period.isClosed()) {
            throw new ClosedPeriodException("The period '" + period.getName() + "' is already closed");
        }
        if (period.isSoftClosed()) {
            throw new ClosedPeriodException("The period '" + period.getName() + "' is already soft-closed");
        }
        softCloseNow(sheetId, user, period);
        return period;
    }

    /** Soft-closes an open period as it stands now, and records it. */
    private void softCloseNow(String sheetId, String user, Period period) {
        Map<Long, BigDecimal> perPerson = new HashMap<>();
        BigDecimal total = figures(sheetId, period, perPerson);
        period.softClose(total, perPerson);
        period.fixCarried(carried(sheetId, period));
        period.fixPoolCuts(poolService.cutsNow(sheetId));
        periods.flush();
        audit.recordOnCommit("PERIOD_SOFT_CLOSED sheet=" + sheetId + " by=" + user.strip()
                + " period=" + period.getName() + " total=" + total.toPlainString());
    }

    /**
     * Fixes an open period's due-total as it stands now (and every pool member's cut as it stands
     * now, whatever the period's dates), and records it (with the suffix at its end). */
    private void closeNow(String sheetId, String user, Period period, String suffix) {
        Map<Long, BigDecimal> perPerson = new HashMap<>();
        BigDecimal total = figures(sheetId, period, perPerson);
        period.close(total, perPerson);
        period.fixCarried(carried(sheetId, period));
        period.fixPoolCuts(poolService.cutsNow(sheetId));
        periods.flush();
        audit.recordOnCommit("PERIOD_CLOSED sheet=" + sheetId + " by=" + user.strip()
                + " period=" + period.getName() + " total=" + total.toPlainString() + suffix);
    }

    /**
     * The period's due-total as it stands now, filling in each person's share of it (by person id).
     */
    private BigDecimal figures(String sheetId, Period period, Map<Long, BigDecimal> perPerson) {
        LocalDate today = sheets.today(sheetId);
        Map<Long, Person> byId = new HashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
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
            if (person == null || !period.contains(c.getDueBy())
                    || !c.countsAs(atEnd.get(c.getId()), person, today)) {
                continue;
            }
            BigDecimal figure = claimService.due(c, person);
            if (figure != null) {
                total = total.add(figure);
                perPerson.merge(person.getId(), figure, BigDecimal::add);
            }
        }
        return total;
    }

    /**
     * Each person's carried figure for the period as it stands now (by person id): the figures (late
     * charge included) of their claims that count which are due by a date inside a period ending
     * before this one starts and were still OPEN or PENDING at the end of this period's last day,
     * plus their opening balance for it.
     */
    private Map<Long, BigDecimal> carried(String sheetId, Period period) {
        LocalDate today = sheets.today(sheetId);
        Map<Long, BigDecimal> perPerson = new HashMap<>();
        Map<Long, Person> byId = new HashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            byId.put(p.getId(), p);
            perPerson.put(p.getId(), BigDecimal.ZERO.setScale(2));
        }
        List<Period> earlier = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(q -> q.getTo().isBefore(period.getFrom()))
                .toList();
        Map<Long, ClaimStatus> atEnd = new HashMap<>();
        for (ClaimLogEntry e : claimService.sheetLog(sheetId)) {
            if (!e.getOn().isAfter(period.getTo())) {
                atEnd.put(e.getClaimId(), e.getStatus());
            }
        }
        for (Claim c : claims.findBySheetIdOrderByListedDescIdDesc(sheetId)) {
            Person person = byId.get(c.getPersonId());
            if (person == null || earlier.stream().noneMatch(q -> q.contains(c.getDueBy()))) {
                continue;
            }
            ClaimStatus status = atEnd.get(c.getId());
            if (status == null || !status.isOpen() || !c.countsAs(status, person, today)) {
                continue;
            }
            BigDecimal figure = claimService.due(c, person);
            if (figure != null) {
                perPerson.merge(person.getId(), figure, BigDecimal::add);
            }
        }
        // Each person's opening balance for the period is carried into it too.
        period.getPersonOpening().forEach((person, opening) -> {
            if (byId.containsKey(person)) perPerson.merge(person, opening, BigDecimal::add);
        });
        return perPerson;
    }

    /**
     * Reopens a closed or soft-closed period, by a steward only: its due-total (and its pool cuts) are live again. Anyone
     * else, or reopening a period that is neither, is refused.
     */
    @Transactional
    public Period reopen(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PeriodNotFoundException(sheetId, id));
        roles.requireAllowed(sheetId, user, "reopen");
        if (period.isLocked()) {
            throw new LockedPeriodException("The period '" + period.getName() + "' is locked");
        }
        if (!period.isFixed()) {
            throw new OpenPeriodException("The period '" + period.getName() + "' is not closed");
        }
        period.reopen();
        periods.flush();
        audit.recordOnCommit("PERIOD_REOPENED sheet=" + sheetId + " by=" + user.strip()
                + " period=" + period.getName());
        return period;
    }

    /**
     * Locks or unlocks a period, by a steward only (a delegated steward included). Anyone else, locking a
     * locked period or unlocking one not locked, is refused.
     */
    @Transactional
    public Period setLocked(String sheetId, String user, Long id, boolean locked) {
        sheets.lock(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PeriodNotFoundException(sheetId, id));
        String name = user.strip();
        if (roles.roleOf(sheetId, name) != net.officefloor.hq.app.role.Role.STEWARD) {
            throw new NotStewardException(name + " is not a steward: only a steward may lock or unlock a period");
        }
        if (period.isLocked() == locked) {
            throw new LockedPeriodException("The period '" + period.getName() + "' is already "
                    + (locked ? "locked" : "unlocked"));
        }
        period.setLocked(locked);
        periods.flush();
        audit.recordOnCommit((locked ? "PERIOD_LOCKED" : "PERIOD_UNLOCKED") + " sheet=" + sheetId + " by=" + name
                + " period=" + period.getName());
        return period;
    }

    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        sheets.get(sheetId);
        return periods.findBySheetIdOrderByFromAsc(sheetId);
    }

    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to, Integer cap) {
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
        if (cap != null && cap < 1) {
            throw new BadPeriodException("A period's claim cap must be at least 1");
        }
        return save(sheetId, user, trimmed, from, to, cap);
    }

    /**
     * Generates one period per calendar month from the from-date's month to the to-date's month,
     * each running from the first to the last day of its month and named yyyy-mm. A month whose
     * name is already a period, or whose days overlap a period on the sheet, is left out. A
     * missing date is the sheet's today; a to-date before the from-date is refused.
     *
     * @return the periods made, earliest first
     */
    @Transactional
    public List<Period> generate(String sheetId, String user, LocalDate from, LocalDate to) {
        sheets.lock(sheetId);
        LocalDate today = sheets.today(sheetId);
        LocalDate start = from == null ? today : from;
        LocalDate end = to == null ? today : to;
        if (start.isAfter(end)) {
            throw new BadPeriodException("The to-date must be on or after the from-date");
        }
        List<Period> made = new java.util.ArrayList<>();
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromAsc(sheetId));
        for (YearMonth month = YearMonth.from(start); !month.isAfter(YearMonth.from(end)); month = month.plusMonths(1)) {
            String name = month.toString();
            LocalDate first = month.atDay(1);
            LocalDate last = month.atEndOfMonth();
            boolean taken = existing.stream().anyMatch(p -> p.getName().strip().equalsIgnoreCase(name)
                    || p.overlaps(first, last));
            if (taken) continue;
            Period period = save(sheetId, user, name, first, last, null);
            existing.add(period);
            made.add(period);
        }
        return made;
    }

    /**
     * Generates the twelve monthly periods of the fiscal year FY<year> (starting on the first of the
     * sheet's fiscal start month in that year), exactly as {@link #generate} does.
     */
    @Transactional
    public List<Period> generateFiscalYear(String sheetId, String user, int year) {
        YearMonth first = YearMonth.of(year, sheets.get(sheetId).getFiscalStartMonth());
        return generate(sheetId, user, first.atDay(1), first.plusMonths(11).atEndOfMonth());
    }

    /**
     * Rolls the fiscal year FY<year> over, by a steward only: generates FY<year+1>'s twelve periods
     * exactly as {@link #generateFiscalYear} does, then adds to each person's opening balance for the
     * new year's first period their open figure at the end of the old year's last period (the figures,
     * late charge included, of their claims that count which are due by a date inside a period of the
     * old year and were OPEN or PENDING at the end of that last period's last day). A period belongs to
     * the fiscal year its from-date falls in. No opening balance is set when the new year's first
     * period already existed. A year with no periods, or anyone but a steward, is refused. After the
     * ROLLOVER record, every period of the old year still open is soft-closed (as {@link #softClose}
     * would), in start-date order.
     *
     * @return the periods made
     */
    @Transactional
    public List<Period> rollover(String sheetId, String user, int year) {
        sheets.lock(sheetId);
        String name = user.strip();
        if (roles.roleOf(sheetId, name) != net.officefloor.hq.app.role.Role.STEWARD) {
            throw new NotStewardException(name + " is not a steward: only a steward may roll the year over");
        }
        int startMonth = sheets.get(sheetId).getFiscalStartMonth();
        List<Period> old = inFiscalYear(sheetId, year, startMonth);
        if (old.isEmpty()) {
            throw new BadPeriodException("FY" + year + " has no periods on sheet " + sheetId);
        }
        Period last = old.stream().max(java.util.Comparator.comparing(Period::getTo)).orElseThrow();

        // Each person's open figure at the end of the old year's last period.
        LocalDate today = sheets.today(sheetId);
        List<Person> everyone = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        Map<Long, Person> byId = new HashMap<>();
        Map<Long, BigDecimal> open = new java.util.LinkedHashMap<>();
        for (Person p : everyone) {
            byId.put(p.getId(), p);
            open.put(p.getId(), BigDecimal.ZERO.setScale(2));
        }
        Map<Long, ClaimStatus> atEnd = new HashMap<>();
        for (ClaimLogEntry e : claimService.sheetLog(sheetId)) {
            if (!e.getOn().isAfter(last.getTo())) {
                atEnd.put(e.getClaimId(), e.getStatus());
            }
        }
        for (Claim c : claims.findBySheetIdOrderByListedDescIdDesc(sheetId)) {
            Person person = byId.get(c.getPersonId());
            if (person == null || old.stream().noneMatch(q -> q.contains(c.getDueBy()))) {
                continue;
            }
            ClaimStatus status = atEnd.get(c.getId());
            if (status == null || !status.isOpen() || !c.countsAs(status, person, today)) {
                continue;
            }
            BigDecimal figure = claimService.due(c, person);
            if (figure != null) {
                open.merge(person.getId(), figure, BigDecimal::add);
            }
        }

        List<Period> made = generateFiscalYear(sheetId, user, year + 1);
        Rollover record = new Rollover(sheetId, year, name, today);
        made.forEach(p -> record.addPeriod(p.getId()));
        // The opening balances go on the new year's first period only when this rollover made it, so
        // rolling a year over again does not carry the same figures in twice.
        Period first = inFiscalYear(sheetId, year + 1, startMonth).stream()
                .min(java.util.Comparator.comparing(Period::getFrom))
                .filter(p -> made.stream().anyMatch(m -> m.getId().equals(p.getId())))
                .orElse(null);
        if (first != null) {
            for (Person p : everyone) {
                BigDecimal amount = open.get(p.getId());
                if (amount.signum() <= 0) continue;
                first.addOpening(p.getId(), amount);
                record.addOpening(first.getId(), p.getId(), amount);
                audit.recordOnCommit("OPENING_SET sheet=" + sheetId + " by=" + name
                        + " name=" + p.getName() + " period=" + first.getName()
                        + " amount=" + amount.toPlainString());
            }
            periods.flush();
        }
        rollovers.saveAndFlush(record);
        audit.recordOnCommit("ROLLOVER sheet=" + sheetId + " by=" + name
                + " fy=FY" + year + " periods=" + made.size());
        // Every period of the old year still open is soft-closed, in start-date order.
        for (Period p : old) {
            if (!p.isFixed()) {
                softCloseNow(sheetId, user, p);
            }
        }
        return made;
    }

    /**
     * Undoes the sheet's last rollover, by a steward only and on the same sheet-today it was made:
     * removes the periods it generated and takes back the opening balances it set. Anyone but a
     * steward, no rollover left to undo, a later (or earlier) day, or a generated period that a claim
     * (of any status) is dated or due inside is refused, changing nothing.
     */
    @Transactional
    public Rollover undoRollover(String sheetId, String user) {
        sheets.lock(sheetId);
        String name = user.strip();
        if (roles.roleOf(sheetId, name) != net.officefloor.hq.app.role.Role.STEWARD) {
            throw new NotStewardException(name + " is not a steward: only a steward may undo a rollover");
        }
        Rollover last = rollovers.findFirstBySheetIdOrderByIdDesc(sheetId)
                .filter(r -> !r.isUndone())
                .orElseThrow(() -> new BadPeriodException("There is no rollover to undo on sheet " + sheetId));
        if (!last.getMadeOn().equals(sheets.today(sheetId))) {
            throw new BadPeriodException("The rollover of FY" + last.getFy()
                    + " can only be undone on the day it was made, " + last.getMadeOn());
        }
        List<Period> generated = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> last.getPeriodIds().contains(p.getId()))
                .toList();
        for (Claim c : claims.findBySheetIdOrderByListedDescIdDesc(sheetId)) {
            for (Period p : generated) {
                if ((c.getDate() != null && p.contains(c.getDate()))
                        || (c.getDueBy() != null && p.contains(c.getDueBy()))) {
                    throw new BadPeriodException("The period '" + p.getName()
                            + "' the rollover made has a claim in it");
                }
            }
        }
        for (Rollover.Opening o : last.getOpenings()) {
            if (last.getPeriodIds().contains(o.getPeriodId())) continue;
            periods.findByIdAndSheetId(o.getPeriodId(), sheetId)
                    .ifPresent(p -> p.takeOpening(o.getPersonId(), o.getAmount()));
        }
        periods.deleteAll(generated);
        last.undo();
        periods.flush();
        rollovers.flush();
        audit.recordOnCommit("ROLLOVER_UNDONE sheet=" + sheetId + " by=" + name + " fy=FY" + last.getFy());
        return last;
    }

    /** The sheet's periods whose from-date falls in the fiscal year FY<year>, earliest first. */
    private List<Period> inFiscalYear(String sheetId, int year, int startMonth) {
        LocalDate start = YearMonth.of(year, startMonth).atDay(1);
        LocalDate end = YearMonth.of(year, startMonth).plusMonths(11).atEndOfMonth();
        return periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> !p.getFrom().isBefore(start) && !p.getFrom().isAfter(end))
                .toList();
    }

    /**
     * Generates the four calendar quarters of the year, named yyyy-Q1 to yyyy-Q4, each as the period
     * form would add it: a quarter whose name is already a period, or whose days overlap a period on
     * the sheet, is left out.
     *
     * @return the periods made, earliest first
     */
    @Transactional
    public List<Period> generateQuarters(String sheetId, String user, int year) {
        sheets.lock(sheetId);
        List<Period> made = new java.util.ArrayList<>();
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromAsc(sheetId));
        for (int q = 1; q <= 4; q++) {
            String name = String.format("%04d-Q%d", year, q);
            YearMonth start = YearMonth.of(year, 3 * q - 2);
            LocalDate first = start.atDay(1);
            LocalDate last = start.plusMonths(2).atEndOfMonth();
            boolean taken = existing.stream().anyMatch(p -> p.getName().strip().equalsIgnoreCase(name)
                    || p.overlaps(first, last));
            if (taken) continue;
            Period period = save(sheetId, user, name, first, last, null);
            existing.add(period);
            made.add(period);
        }
        return made;
    }

    /** Stores a checked period and records it. */
    private Period save(String sheetId, String user, String name, LocalDate from, LocalDate to, Integer cap) {
        Period period = periods.saveAndFlush(new Period(sheetId, name, from, to, cap));
        audit.recordOnCommit("PERIOD_ADDED sheet=" + sheetId + " by=" + user.strip()
                + " period=" + period.getName() + " from=" + period.getFrom() + " to=" + period.getTo()
                + (period.getCap() == null ? "" : " cap=" + period.getCap()));
        return period;
    }
}
