package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final Audit audit;
    private final RollupService rollup;
    private final RoleService roles;
    private final net.officefloor.hq.app.person.PersonRepository people;
    private final net.officefloor.hq.app.pool.PoolHistoryService poolCuts;
    private final RolloverRepository rollovers;
    private final net.officefloor.hq.app.claim.ClaimRepository claims;

    public PeriodService(PeriodRepository periods, SheetService sheets, SheetRepository sheetRows, Audit audit,
            RollupService rollup, RoleService roles, net.officefloor.hq.app.person.PersonRepository people,
            net.officefloor.hq.app.pool.PoolHistoryService poolCuts, RolloverRepository rollovers,
            net.officefloor.hq.app.claim.ClaimRepository claims) {
        this.rollovers = rollovers;
        this.claims = claims;
        this.poolCuts = poolCuts;
        this.people = people;
        this.rollup = rollup;
        this.roles = roles;
        this.periods = periods;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /** The periods of a sheet, earliest first. */
    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        return periods.findBySheetIdOrderByFromDateAsc(sheetId);
    }

    /**
     * Add a period. Refused when its from-date is after its to-date, its name is already used on the
     * sheet, or its dates overlap another period's. The sheet row is locked meanwhile, so two users
     * adding overlapping periods at the same moment cannot both succeed.
     */
    @Transactional
    public Period add(String sheetId, String name, LocalDate from, LocalDate to, String by) {
        return add(sheetId, name, from, to, null, by);
    }

    /** Add a period, as above, with a cap on each person's open claims in it (null: none). */
    @Transactional
    public Period add(String sheetId, String name, LocalDate from, LocalDate to, Integer cap, String by) {
        if (from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from must be on or before to");
        }
        sheets.load(sheetId);
        sheetRows.findForUpdate(sheetId).orElseThrow();
        if (periods.existsBySheetIdAndNameIgnoreCase(sheetId, name)) {
            throw nameInUse();
        }
        if (periods.findBySheetIdOrderByFromDateAsc(sheetId).stream().anyMatch(p -> p.overlaps(from, to))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "overlaps another period");
        }
        Period saved;
        try {
            Period period = new Period(sheetId, name, from, to);
            period.setCap(cap);
            saved = periods.saveAndFlush(period);
        } catch (DataIntegrityViolationException e) {
            throw nameInUse();
        }
        if (cap != null) {
            audit.change("PERIOD_ADDED", sheetId, by, "period", name, "from", from, "to", to, "cap", cap);
        } else {
            audit.change("PERIOD_ADDED", sheetId, by, "period", name, "from", from, "to", to);
        }
        return saved;
    }

    /**
     * Generate one period per calendar month from the from-date's month to the to-date's month, each
     * from the first to the last day of its month, named yyyy-mm, each written as PERIOD_ADDED. A month
     * whose name is already a period of the sheet, or whose days overlap one, is left out. Refused when
     * the to-date is before the from-date. Returns how many were made.
     */
    @Transactional
    public int generate(String sheetId, LocalDate from, LocalDate to, String by) {
        if (to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "to must be on or after from");
        }
        sheets.load(sheetId);
        sheetRows.findForUpdate(sheetId).orElseThrow();
        if (roles.isViewer(sheetId, by) || sheets.isArchived(sheetId)) {
            return 0; // a viewer's (or an archived sheet's) generate goes through and makes nothing
        }
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromDateAsc(sheetId));
        int made = 0;
        for (java.time.YearMonth m = java.time.YearMonth.from(from); !m.isAfter(java.time.YearMonth.from(to)); m = m.plusMonths(1)) {
            String name = m.toString();
            LocalDate start = m.atDay(1);
            LocalDate end = m.atEndOfMonth();
            if (existing.stream().anyMatch(p -> p.getName().equalsIgnoreCase(name) || p.overlaps(start, end))) {
                continue;
            }
            Period saved = periods.saveAndFlush(new Period(sheetId, name, start, end));
            existing.add(saved);
            audit.change("PERIOD_ADDED", sheetId, by, "period", name, "from", start, "to", end);
            made++;
        }
        return made;
    }

    /**
     * Roll fiscal year FY&lt;year&gt; over: generate the next fiscal year's twelve monthly periods exactly as
     * the fiscal year generator does, then add each person's open figure at the end of the old year's
     * last period (the due of their claims that count, belonging to a period of the old year, OPEN or
     * PENDING at that period's end) to their opening balance for the new year's first period, each
     * that is not 0.00 written as OPENING_SET (none when the year was already rolled over and not undone), then ROLLOVER,
     * then soft-close each period of the old year still open, in start-date order, as a soft close would. Only a steward may roll over (403); refused when the old
     * year has no periods (409). Returns how many periods were made.
     */
    @Transactional
    public int rollover(String sheetId, int year, String by) {
        sheets.load(sheetId);
        sheetRows.findForUpdate(sheetId).orElseThrow();
        if (roles.roleOf(sheetId, by) != net.officefloor.hq.app.role.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward may roll the year over");
        }
        int month = sheets.settings(sheetId).fiscalStartMonth();
        java.time.YearMonth oldFirst = java.time.YearMonth.of(year, month);
        LocalDate oldFrom = oldFirst.atDay(1);
        LocalDate oldTo = oldFirst.plusMonths(11).atEndOfMonth();
        List<Period> old = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> !p.getFromDate().isBefore(oldFrom) && !p.getFromDate().isAfter(oldTo))
                .toList();
        if (old.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the year has no periods");
        }
        LocalDate lastEnd = old.stream().map(Period::getToDate).max(Comparator.naturalOrder()).orElseThrow();
        List<LocalDate[]> ranges = old.stream().map(p -> new LocalDate[] {p.getFromDate(), p.getToDate()}).toList();
        Map<Long, java.math.BigDecimal> open = rollup.personPeriodCarried(sheetId, lastEnd, ranges);

        java.time.YearMonth newFirst = oldFirst.plusYears(1);
        LocalDate newFrom = newFirst.atDay(1);
        LocalDate newTo = newFirst.plusMonths(11).atEndOfMonth();
        java.util.Set<Long> before = new java.util.HashSet<>();
        periods.findBySheetIdOrderByFromDateAsc(sheetId).forEach(p -> before.add(p.getId()));
        int made = generate(sheetId, newFrom, newTo, by);

        List<Period> all = periods.findBySheetIdOrderByFromDateAsc(sheetId);
        // kept as the sheet's last rollover, so whoever made it may undo it the same sheet-today
        Rollover record = rollovers.findById(sheetId).orElseGet(() -> new Rollover(sheetId));
        // a year already rolled over has carried its open figures once: rolled over again, it carries none
        boolean again = record.getRolledYears().contains(year);
        record.reset(year, by, sheets.today(sheetId));
        record.getRolledYears().add(year);
        all.stream().map(Period::getId).filter(id -> !before.contains(id)).forEach(record.getPeriodIds()::add);
        java.util.Optional<Period> first = all.stream().filter(p -> p.contains(newFrom)).findFirst()
                .or(() -> all.stream().filter(p -> !p.getFromDate().isBefore(newFrom) && !p.getFromDate().isAfter(newTo))
                        .findFirst());
        if (first.isPresent() && !again) {
            Period target = first.get();
            Map<Long, String> names = new java.util.HashMap<>();
            people.findBySheetIdOrderByPositionAscIdAsc(sheetId).forEach(p -> names.put(p.getId(), p.getName()));
            for (Map.Entry<Long, java.math.BigDecimal> e : open.entrySet()) {
                java.math.BigDecimal amount = e.getValue().setScale(2, java.math.RoundingMode.HALF_UP);
                if (amount.signum() == 0) {
                    continue; // nothing carried: the opening balance is unchanged, so nothing is written
                }
                target.addOpening(e.getKey(), amount);
                record.getOpenings().merge(e.getKey(), amount, java.math.BigDecimal::add);
                record.setOpeningPeriodId(target.getId());
                audit.change("OPENING_SET", sheetId, by, "name", names.get(e.getKey()), "period", target.getName(),
                        "amount", amount.toPlainString());
            }
            periods.saveAndFlush(target);
        }
        rollovers.saveAndFlush(record);
        audit.change("ROLLOVER", sheetId, by, "fy", "FY" + year, "periods", made);
        // every period of the old year still open is soft-closed, in start-date order
        for (Period period : periods.findBySheetIdOrderByFromDateAsc(sheetId)) {
            if (!period.isClosed() && !period.getFromDate().isBefore(oldFrom) && !period.getFromDate().isAfter(oldTo)) {
                doSoftClose(period, by);
            }
        }
        return made;
    }

    /**
     * Undo the sheet's last rollover: the periods it generated are removed and the opening balances it
     * set are taken back, written as ROLLOVER_UNDONE. Refused (409) when there is no rollover to undo,
     * when the sheet's today is no longer the day it was made, when anyone but the steward who made it
     * asks, or when a claim now belongs to one of the periods it generated (its period date falls in
     * one, whatever its status).
     */
    @Transactional
    public void undoRollover(String sheetId, String by) {
        sheets.load(sheetId);
        sheetRows.findForUpdate(sheetId).orElseThrow();
        Rollover record = rollovers.findById(sheetId).filter(r -> !r.isUndone())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no rollover to undo"));
        if (!record.getMadeBy().equals(by) || roles.roleOf(sheetId, by) != net.officefloor.hq.app.role.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only the steward who rolled over may undo it");
        }
        if (!record.getMadeOn().equals(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a rollover may be undone only the day it was made");
        }
        List<Period> generated = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> record.getPeriodIds().contains(p.getId()))
                .toList();
        boolean used = claims.findBySheetIdOrderByIdDesc(sheetId).stream()
                .map(net.officefloor.hq.app.claim.Claim::getPeriodDate)
                .filter(java.util.Objects::nonNull)
                .anyMatch(d -> generated.stream().anyMatch(p -> p.contains(d)));
        if (used) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim belongs to a period the rollover made");
        }
        Long target = record.getOpeningPeriodId();
        if (target != null && !record.getPeriodIds().contains(target)) {
            periods.findById(target).ifPresent(p -> {
                record.getOpenings().forEach(p::takeOpening);
                periods.saveAndFlush(p);
            });
        }
        periods.deleteAll(generated);
        periods.flush();
        record.markUndone();
        rollovers.saveAndFlush(record);
        audit.change("ROLLOVER_UNDONE", sheetId, by, "fy", "FY" + record.getFy());
    }

    /**
     * Generate the four calendar quarters of a year, named yyyy-Q1 to yyyy-Q4, each from the first day
     * of its first month to the last day of its third, each written as PERIOD_ADDED. A quarter whose
     * name is already a period of the sheet, or whose days overlap one, is left out. Returns how many
     * were made.
     */
    @Transactional
    public int generateQuarters(String sheetId, int year, String by) {
        sheets.load(sheetId);
        sheetRows.findForUpdate(sheetId).orElseThrow();
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromDateAsc(sheetId));
        int made = 0;
        for (int q = 1; q <= 4; q++) {
            String name = year + "-Q" + q;
            java.time.YearMonth first = java.time.YearMonth.of(year, 3 * q - 2);
            LocalDate start = first.atDay(1);
            LocalDate end = first.plusMonths(2).atEndOfMonth();
            if (existing.stream().anyMatch(p -> p.getName().equalsIgnoreCase(name) || p.overlaps(start, end))) {
                continue;
            }
            Period saved = periods.saveAndFlush(new Period(sheetId, name, start, end));
            existing.add(saved);
            audit.change("PERIOD_ADDED", sheetId, by, "period", name, "from", start, "to", end);
            made++;
        }
        return made;
    }

    /**
     * Close a period, fixing each person's due-total for it (and so its own) as it is now; later rate changes do not alter it. Refused
     * when the period is already closed. The sheet row is locked meanwhile, so the total is taken
     * against a settled store.
     */
    @Transactional
    public Period close(String sheetId, String name, String by) {
        sheets.load(sheetId);
        sheetRows.findForUpdate(sheetId).orElseThrow();
        Period period = periods.findBySheetIdAndName(sheetId, name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        roles.require(sheetId, by, "close", HttpStatus.FORBIDDEN, "your role may not close a period");
        if (period.isHardClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is already closed");
        }
        return doClose(period, by, false);
    }

    /**
     * Soft-close an open period: each person's due-total for it (and so its own) is fixed as it is
     * now, but claims dated inside it can still change. Refused when the period is already closed or
     * soft-closed. Needs the same permission as a close.
     */
    @Transactional
    public Period softClose(String sheetId, String name, String by) {
        sheets.load(sheetId);
        sheetRows.findForUpdate(sheetId).orElseThrow();
        Period period = periods.findBySheetIdAndName(sheetId, name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        roles.require(sheetId, by, "close", HttpStatus.FORBIDDEN, "your role may not close a period");
        if (period.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    period.isSoft() ? "the period is already soft-closed" : "the period is already closed");
        }
        return doSoftClose(period, by);
    }

    private Period doSoftClose(Period period, String by) {
        String sheetId = period.getSheetId();
        period.close(rollup.personPeriodDueTotals(sheetId, period.getFromDate(), period.getToDate()),
                carried(period), true);
        period.fixCuts(poolCuts.cutsNow(sheetId));
        Period saved = periods.saveAndFlush(period);
        audit.change("PERIOD_SOFT_CLOSED", sheetId, by, "period", period.getName(), "total",
                saved.getClosedTotal().toPlainString());
        return saved;
    }

    /**
     * When the sheet's today changes with grace days set, close every open period whose to-date plus
     * the grace days is before the new today, in order of their to-dates, each as a close by hand
     * would, its PERIOD_CLOSED line marked auto=yes.
     */
    @EventListener
    @Transactional
    public void autoClose(SheetService.TodayChanged changed) {
        if (changed.graceDays() == null) {
            return;
        }
        sheetRows.findForUpdate(changed.sheetId()).orElseThrow();
        List<Period> due = periods.findBySheetIdOrderByFromDateAsc(changed.sheetId()).stream()
                .filter(p -> !p.isClosed()) // open only: a soft-closed period keeps its fixed figures
                .filter(p -> p.getToDate().plusDays(changed.graceDays()).isBefore(changed.today()))
                .sorted(Comparator.comparing(Period::getToDate))
                .toList();
        for (Period period : due) {
            doClose(period, changed.by(), true);
        }
    }

    private Period doClose(Period period, String by, boolean auto) {
        String sheetId = period.getSheetId();
        period.close(rollup.personPeriodDueTotals(sheetId, period.getFromDate(), period.getToDate()),
                carried(period), false);
        period.fixCuts(poolCuts.cutsNow(sheetId));
        Period saved = periods.saveAndFlush(period);
        if (auto) {
            audit.change("PERIOD_CLOSED", sheetId, by, "period", period.getName(), "total",
                    saved.getClosedTotal().toPlainString(), "auto", "yes");
        } else {
            audit.change("PERIOD_CLOSED", sheetId, by, "period", period.getName(), "total",
                    saved.getClosedTotal().toPlainString());
        }
        return saved;
    }

    /**
     * Each person's carried figure for a period now: from the periods ending before it starts, plus
     * their opening balance for it.
     */
    private Map<Long, java.math.BigDecimal> carried(Period period) {
        List<java.time.LocalDate[]> earlier = periods.findBySheetIdOrderByFromDateAsc(period.getSheetId()).stream()
                .filter(q -> q.getToDate().isBefore(period.getFromDate()))
                .map(q -> new java.time.LocalDate[] {q.getFromDate(), q.getToDate()})
                .toList();
        Map<Long, java.math.BigDecimal> carried = new java.util.LinkedHashMap<>(
                rollup.personPeriodCarried(period.getSheetId(), period.getToDate(), earlier));
        period.getPersonOpenings().forEach((id, amount) -> carried.computeIfPresent(id, (k, v) -> v.add(amount)));
        return carried;
    }

    /**
     * Reopen a closed period: its due-total is live again, its claims showing and totalling their
     * current figures. Only a steward may reopen (403 otherwise); refused when the period is not
     * closed (409).
     */
    @Transactional
    public Period reopen(String sheetId, String name, String by) {
        sheets.load(sheetId);
        sheetRows.findForUpdate(sheetId).orElseThrow();
        Period period = periods.findBySheetIdAndName(sheetId, name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        roles.require(sheetId, by, "reopen", HttpStatus.FORBIDDEN, "your role may not reopen a period");
        if (!period.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is not closed");
        }
        if (period.isLocked()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is locked");
        }
        period.reopen();
        Period saved = periods.saveAndFlush(period);
        audit.change("PERIOD_REOPENED", sheetId, by, "period", name);
        return saved;
    }

    /**
     * Lock a period: it cannot then be reopened. Only a steward may lock (403 otherwise); refused when
     * the period is already locked (409).
     */
    @Transactional
    public Period lock(String sheetId, String name, String by) {
        return setLocked(sheetId, name, by, true);
    }

    /**
     * Unlock a locked period. Only a steward may unlock (403 otherwise); refused when the period is
     * not locked (409).
     */
    @Transactional
    public Period unlock(String sheetId, String name, String by) {
        return setLocked(sheetId, name, by, false);
    }

    private Period setLocked(String sheetId, String name, String by, boolean lock) {
        sheets.load(sheetId);
        sheetRows.findForUpdate(sheetId).orElseThrow();
        Period period = periods.findBySheetIdAndName(sheetId, name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        if (roles.roleOf(sheetId, by) != net.officefloor.hq.app.role.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "only a steward may " + (lock ? "lock" : "unlock") + " a period");
        }
        if (period.isLocked() == lock) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    lock ? "the period is already locked" : "the period is not locked");
        }
        period.setLocked(lock);
        Period saved = periods.saveAndFlush(period);
        audit.change(lock ? "PERIOD_LOCKED" : "PERIOD_UNLOCKED", sheetId, by, "period", name);
        return saved;
    }

    /** The period of a sheet whose dates contain this date, if any. */
    @Transactional(readOnly = true)
    public java.util.Optional<Period> periodOn(String sheetId, LocalDate on) {
        return periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> p.contains(on)).findFirst();
    }

    /** Whether a soft-closed period of the sheet contains the date. */
    @Transactional(readOnly = true)
    public boolean softClosedOn(String sheetId, LocalDate on) {
        return periods.softClosedOn(sheetId, on);
    }

    /** Refuse a change to a claim whose due-by (the date given) is inside a closed period of the sheet. */
    @Transactional(readOnly = true)
    public void requireOpenOn(String sheetId, LocalDate on) {
        if (periods.closedOn(sheetId, on)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim's due-by is in a closed period");
        }
    }

    private static ResponseStatusException nameInUse() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "a period of that name is on the sheet");
    }
}
