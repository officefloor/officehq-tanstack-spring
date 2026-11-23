package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.role.Permission;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.sheet.TodayChanged;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's periods: uniquely named, inclusive date ranges that never overlap. */
@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RoleService roles;
    private final net.officefloor.hq.app.pool.PoolViews poolViews;
    private final LastRolloverRepository lastRollovers;

    public PeriodService(PeriodRepository periods, SheetService sheets, Audit audit, RollupService rollup,
            RoleService roles, net.officefloor.hq.app.pool.PoolViews poolViews, LastRolloverRepository lastRollovers) {
        this.lastRollovers = lastRollovers;
        this.poolViews = poolViews;
        this.roles = roles;
        this.periods = periods;
        this.rollup = rollup;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        return periods.findBySheetIdOrderByFromDateAsc(sheetId);
    }

    /** Add a period; a blank from-date is the sheet's today. Refused when its name is taken, its
     *  to-date is before its from-date, or it overlaps another period on the sheet. */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        return add(sheetId, user, name, from, to, null);
    }

    /** Add a period as {@link #add(String, String, String, LocalDate, LocalDate)} does, capping the
     *  OPEN or PENDING claims each person may have in it ({@code cap} at least 1; null for none). */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to, Integer cap) {
        // Lock the sheet so two periods added at once cannot both pass the overlap check.
        sheets.lock(sheetId, user);
        String trimmed = name.trim();
        LocalDate start = from != null ? from : sheets.today(sheetId);
        if (to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The period ends before it starts");
        }
        if (periods.existsBySheetIdAndNameIgnoreCase(sheetId, trimmed)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That period name is already in use");
        }
        if (periods.findBySheetIdOrderByFromDateAsc(sheetId).stream().anyMatch(p -> p.overlaps(start, to))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That period overlaps another");
        }
        if (cap != null && cap < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A cap is a whole number of at least 1");
        }
        Period period = new Period(sheetId, trimmed, start, to);
        period.setClaimCap(cap);
        Period saved = periods.saveAndFlush(period);
        audit.recordOnCommit("PERIOD_ADDED sheet=" + sheetId + " by=" + user
                + " period=" + saved.getName() + " from=" + saved.getFromDate() + " to=" + saved.getToDate()
                + (cap != null ? " cap=" + cap : ""));
        return saved;
    }

    /** Generate one period per calendar month from the from-date's month to the to-date's month,
     *  each from the first to the last day of its month and named yyyy-mm; a blank from-date is the
     *  sheet's today. A month whose name is taken, whose days overlap a period on the sheet, or that
     *  lies in a fiscal year rolled over (and not undone) is left out. Refused when the to-date is
     *  before the from-date. Returns how many were made: none to make makes nothing and changes
     *  nothing, so it is answered with 0 before the sheet is locked for a change. */
    @Transactional
    public int generate(String sheetId, String user, LocalDate from, LocalDate to) {
        LocalDate start = from != null ? from : sheets.today(sheetId);
        if (to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The to-date is before the from-date");
        }
        if (toGenerate(sheetId, start, to, periods.findBySheetIdOrderByFromDateAsc(sheetId)).isEmpty()) {
            return 0;
        }
        sheets.lock(sheetId, user);
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromDateAsc(sheetId));
        int made = 0;
        for (java.time.YearMonth month : toGenerate(sheetId, start, to, existing)) {
            String name = String.format("%04d-%02d", month.getYear(), month.getMonthValue());
            Period saved = periods.saveAndFlush(new Period(sheetId, name, month.atDay(1), month.atEndOfMonth()));
            existing.add(saved);
            audit.recordOnCommit("PERIOD_ADDED sheet=" + sheetId + " by=" + user
                    + " period=" + saved.getName() + " from=" + saved.getFromDate() + " to=" + saved.getToDate());
            made++;
        }
        return made;
    }

    /** The months from {@code start}'s to {@code to}'s that {@link #generate} would make. */
    private List<java.time.YearMonth> toGenerate(String sheetId, LocalDate start, LocalDate to, List<Period> existing) {
        int startMonth = roles.fiscalStartMonth(sheetId);
        java.util.Set<Integer> rolled = lastRollovers.findById(sheetId).map(LastRollover::getRolledYears)
                .orElse(java.util.Set.of());
        List<java.time.YearMonth> months = new java.util.ArrayList<>();
        for (java.time.YearMonth month = java.time.YearMonth.from(start);
                !month.isAfter(java.time.YearMonth.from(to)); month = month.plusMonths(1)) {
            String name = String.format("%04d-%02d", month.getYear(), month.getMonthValue());
            LocalDate first = month.atDay(1);
            LocalDate last = month.atEndOfMonth();
            int fiscalYear = month.getMonthValue() >= startMonth ? month.getYear() : month.getYear() - 1;
            if (rolled.contains(fiscalYear)
                    || existing.stream().anyMatch(p -> p.getName().equalsIgnoreCase(name) || p.overlaps(first, last))) {
                continue;
            }
            months.add(month);
        }
        return months;
    }

    /** Generate the twelve monthly periods of fiscal year FY{@code year} (from the first day of the
     *  sheet's fiscal start month in {@code year}), exactly as {@link #generate} does. */
    @Transactional
    public int generateFiscalYear(String sheetId, String user, int year) {
        int month = sheets.lock(sheetId, user).getFiscalStartMonth();
        LocalDate first = LocalDate.of(year, month, 1);
        return generate(sheetId, user, first, first.plusMonths(12).minusDays(1));
    }

    /** Generate the four calendar quarters of {@code year} as periods named yyyy-Q1 to yyyy-Q4, each
     *  as {@link #add} would add it; a quarter whose name is taken or whose days overlap a period on
     *  the sheet is left out. Returns how many were made. */
    @Transactional
    public int generateQuarters(String sheetId, String user, int year) {
        sheets.lock(sheetId, user);
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromDateAsc(sheetId));
        int made = 0;
        for (int q = 1; q <= 4; q++) {
            String name = String.format("%04d-Q%d", year, q);
            LocalDate first = LocalDate.of(year, (q - 1) * 3 + 1, 1);
            LocalDate last = first.plusMonths(3).minusDays(1);
            if (existing.stream().anyMatch(p -> p.getName().equalsIgnoreCase(name) || p.overlaps(first, last))) {
                continue;
            }
            Period saved = periods.saveAndFlush(new Period(sheetId, name, first, last));
            existing.add(saved);
            audit.recordOnCommit("PERIOD_ADDED sheet=" + sheetId + " by=" + user
                    + " period=" + saved.getName() + " from=" + saved.getFromDate() + " to=" + saved.getToDate());
            made++;
        }
        return made;
    }

    /** Close a period (open or soft-closed), fixing its due-total afresh as it stands now. Refused
     *  when it is already closed. */
    @Transactional
    public Period close(String sheetId, String user, String name) {
        // Lock the sheet so no claim change slips into the period while its total is fixed.
        sheets.lock(sheetId, user);
        roles.requireAllowed(sheetId, user, Permission.CLOSE, "Your role may not close a period");
        Period period = periods.findBySheetIdAndName(sheetId, name.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        if (period.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That period is already closed");
        }
        return fix(sheetId, user, period, "");
    }

    /** Soft-close an open period: fix its figures as they stand now, while claims dated in it may
     *  still be added and changed. Refused when it is already closed or soft-closed. */
    @Transactional
    public Period softClose(String sheetId, String user, String name) {
        sheets.lock(sheetId, user);
        roles.requireAllowed(sheetId, user, Permission.CLOSE, "Your role may not close a period");
        Period period = periods.findBySheetIdAndName(sheetId, name.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        if (period.isClosed() || period.isSoftClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That period is already closed");
        }
        return softFix(sheetId, user, period);
    }

    /** Soft-close an open period now: fix its figures as they stand and audit PERIOD_SOFT_CLOSED. The
     *  caller holds the sheet lock and has checked the period is open. */
    Period softFix(String sheetId, String user, Period period) {
        period.softClose(rollup.dueByPersonBetween(sheetId, period.getFromDate(), period.getToDate()),
                carried(sheetId, period));
        fixPoolCuts(sheetId, period);
        Period saved = periods.saveAndFlush(period);
        audit.recordOnCommit("PERIOD_SOFT_CLOSED sheet=" + sheetId + " by=" + user
                + " period=" + saved.getName() + " total=" + saved.getClosedTotal().toPlainString());
        return saved;
    }

    /** Each person's carried figure for a period as it stands now (see {@link RollupService#carriedByPerson}). */
    private java.util.Map<Long, java.math.BigDecimal> carried(String sheetId, Period period) {
        List<Period> all = periods.findBySheetIdOrderByFromDateAsc(sheetId);
        java.util.Map<Long, java.math.BigDecimal> carried = rollup.carriedByPerson(sheetId, period.getFromDate(),
                period.getToDate(), day -> all.stream().filter(p -> p.contains(day)).findFirst().map(Period::getToDate));
        // A person's opening balance for the period counts in their carried figure.
        carried.replaceAll((person, figure) -> figure.add(period.getPersonOpenings()
                .getOrDefault(person, java.math.BigDecimal.ZERO)).setScale(2));
        return carried;
    }

    /** Fix every pool member's cut for the period as it stands at this moment (the sheet's pools now). */
    private void fixPoolCuts(String sheetId, Period period) {
        java.util.Map<String, java.math.BigDecimal> cuts = new java.util.HashMap<>();
        poolViews.cutsByMember(sheetId, null).forEach((member, cut) ->
                cuts.put(member, cut == null ? null : new java.math.BigDecimal(cut)));
        period.fixPoolCuts(cuts);
    }

    /** Close a period now: fix its due-total as it stands and audit it, with {@code tail} at the end. */
    private Period fix(String sheetId, String user, Period period, String tail) {
        period.close(rollup.dueByPersonBetween(sheetId, period.getFromDate(), period.getToDate()),
                carried(sheetId, period));
        fixPoolCuts(sheetId, period);
        Period saved = periods.saveAndFlush(period);
        audit.recordOnCommit("PERIOD_CLOSED sheet=" + sheetId + " by=" + user
                + " period=" + saved.getName() + " total=" + saved.getClosedTotal().toPlainString() + tail);
        return saved;
    }

    /** Auto close: when the sheet's today changes and it has grace days, every open period whose
     *  to-date plus the grace days is before the new today is closed, in order of their to-dates,
     *  as a close by hand would, each audited with {@code auto=yes}. Runs inside the today change
     *  (the sheet is already locked by it). */
    @EventListener
    public void onTodayChanged(TodayChanged changed) {
        if (changed.graceDays() == null) {
            return;
        }
        List<Period> due = periods.findBySheetIdOrderByFromDateAsc(changed.sheetId()).stream()
                .filter(p -> !p.isClosed() && !p.isSoftClosed())
                .filter(p -> p.getToDate().plusDays(changed.graceDays()).isBefore(changed.today()))
                .sorted(Comparator.comparing(Period::getToDate))
                .toList();
        for (Period period : due) {
            fix(changed.sheetId(), changed.user(), period, " auto=yes");
        }
    }

    /** Reopen a closed or soft-closed period, making its due-total live again. Only a role the permission matrix allows may (by default a steward); refused when
     *  the period is open. */
    @Transactional
    public Period reopen(String sheetId, String user, String name) {
        sheets.lock(sheetId, user);
        roles.requireAllowed(sheetId, user, Permission.REOPEN, "Your role may not reopen a period");
        Period period = periods.findBySheetIdAndName(sheetId, name.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        if (!period.isClosed() && !period.isSoftClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That period is not closed");
        }
        if (period.isLocked()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That period is locked");
        }
        period.reopen();
        Period saved = periods.saveAndFlush(period);
        audit.recordOnCommit("PERIOD_REOPENED sheet=" + sheetId + " by=" + user + " period=" + saved.getName());
        return saved;
    }

    /** Lock a period so it cannot be reopened. Only a steward may; refused when it is already locked. */
    @Transactional
    public Period lock(String sheetId, String user, String name) {
        return setLocked(sheetId, user, name, true);
    }

    /** Unlock a locked period. Only a steward may; refused when it is not locked. */
    @Transactional
    public Period unlock(String sheetId, String user, String name) {
        return setLocked(sheetId, user, name, false);
    }

    private Period setLocked(String sheetId, String user, String name, boolean locked) {
        sheets.lock(sheetId, user);
        if (roles.roleOf(sheetId, user) != net.officefloor.hq.app.role.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward may lock or unlock a period");
        }
        Period period = periods.findBySheetIdAndName(sheetId, name.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        if (period.isLocked() == locked) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    locked ? "That period is already locked" : "That period is not locked");
        }
        period.setLocked(locked);
        Period saved = periods.saveAndFlush(period);
        audit.recordOnCommit((locked ? "PERIOD_LOCKED" : "PERIOD_UNLOCKED") + " sheet=" + sheetId + " by=" + user
                + " period=" + saved.getName());
        return saved;
    }

    /** Refuse a change to a claim whose period day (its due-by) is inside a closed period. */
    @Transactional(readOnly = true)
    public void requireOpen(String sheetId, LocalDate day) {
        if (day != null && periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .anyMatch(p -> p.isClosed() && p.contains(day))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That date is in a closed period");
        }
    }

    /** The period a day falls in, if any (periods never overlap). */
    @Transactional(readOnly = true)
    public java.util.Optional<Period> periodOf(String sheetId, LocalDate day) {
        return periods.findBySheetIdOrderByFromDateAsc(sheetId).stream().filter(p -> p.contains(day)).findFirst();
    }
}
