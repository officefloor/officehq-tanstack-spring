package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.List;
import java.math.BigDecimal;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.rollup.RollupService;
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
    private final Audit audit;
    private final RollupService rollup;
    private final RoleService roles;
    private final net.officefloor.hq.app.pool.PoolCutFreezer cuts;

    public PeriodService(PeriodRepository periods, SheetService sheets, Audit audit, RollupService rollup,
            RoleService roles, net.officefloor.hq.app.pool.PoolCutFreezer cuts) {
        this.roles = roles;
        this.cuts = cuts;
        this.periods = periods;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    @Transactional
    public List<Period> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return periods.findBySheetIdOrderByFromDateAsc(sheetId);
    }

    /** Adds a period from the from-date (null: the sheet's today) to the to-date, both inclusive.
     *  Refused when the name is taken on the sheet, the dates are reversed, or it overlaps another. */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        return add(sheetId, user, name, from, to, null);
    }

    /** As {@link #add(String, String, String, LocalDate, LocalDate)}, with a cap on each person's
     *  OPEN or PENDING claims in the period (null: none); refused when the cap is not above 0. */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to, Integer cap) {
        // Holds the sheet row until the transaction ends, so two users adding periods at once
        // cannot both pass the overlap check.
        sheets.lock(sheetId, user);
        String trimmed = name.strip();
        LocalDate start = from != null ? from : sheets.today(sheetId, user);
        if (start.isAfter(to)) {
            throw refused("a period's from-date must be on or before its to-date");
        }
        if (cap != null && cap < 1) {
            throw refused("a period's cap is a whole number of at least 1");
        }
        if (periods.existsBySheetIdAndNameIgnoreCase(sheetId, trimmed)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a period of that name is already on the sheet");
        }
        if (periods.overlaps(sheetId, start, to)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period overlaps another");
        }
        Period saved;
        try {
            Period period = new Period(sheetId, trimmed, start, to);
            period.setCap(cap);
            saved = periods.saveAndFlush(period);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "period added meanwhile; try again");
        }
        audit.recordChange("PERIOD_ADDED sheet=" + sheetId + " by=" + user + " period=" + saved.getName()
                + " from=" + saved.getFromDate() + " to=" + saved.getToDate()
                + (saved.getCap() == null ? "" : " cap=" + saved.getCap()));
        return saved;
    }

    /** Generates one period per calendar month from the from-date's month (null: the sheet's today)
     *  to the to-date's month, each from the first to the last day of its month and named yyyy-mm.
     *  A month whose name is already a period, or whose days overlap a period, is left out; the
     *  others are still made. Refused when the to-date is before the from-date. Returns those made. */
    @Transactional
    public List<Period> generate(String sheetId, String user, LocalDate from, LocalDate to) {
        sheets.lock(sheetId, user);
        if (viewerOrArchived(sheetId, user)) {
            return List.of();
        }
        LocalDate start = from != null ? from : sheets.today(sheetId, user);
        if (to.isBefore(start)) {
            throw refused("the to-date must be on or after the from-date");
        }
        List<Period> made = new java.util.ArrayList<>();
        java.time.YearMonth last = java.time.YearMonth.from(to);
        for (java.time.YearMonth m = java.time.YearMonth.from(start); !m.isAfter(last); m = m.plusMonths(1)) {
            String name = String.format("%04d-%02d", m.getYear(), m.getMonthValue());
            LocalDate first = m.atDay(1);
            LocalDate end = m.atEndOfMonth();
            if (periods.existsBySheetIdAndNameIgnoreCase(sheetId, name) || periods.overlaps(sheetId, first, end)) {
                continue;
            }
            Period saved = periods.saveAndFlush(new Period(sheetId, name, first, end));
            audit.recordChange("PERIOD_ADDED sheet=" + sheetId + " by=" + user + " period=" + saved.getName()
                    + " from=" + saved.getFromDate() + " to=" + saved.getToDate());
            made.add(saved);
        }
        return made;
    }

    /** A viewer, or anyone on an archived sheet, generates nothing: a generate reports 0 made. */
    private boolean viewerOrArchived(String sheetId, String user) {
        return roles.isViewer(sheetId, user) || roles.isArchived(sheetId);
    }

    /** The sheet's fiscal year start month (1 to 12). */
    @Transactional
    public int fiscalStartMonth(String sheetId, String user) {
        return sheets.load(sheetId, user).getFiscalStartMonth();
    }

    /** Generates the twelve monthly periods of the fiscal year FY{@code year} (the one whose first
     *  day falls in that calendar year), exactly as {@link #generate} does from its first to its
     *  last day. Returns those made. */
    @Transactional
    public List<Period> generateFiscalYear(String sheetId, String user, int year) {
        int startMonth = sheets.lock(sheetId, user).getFiscalStartMonth();
        LocalDate first = LocalDate.of(year, startMonth, 1);
        return generate(sheetId, user, first, first.plusYears(1).minusDays(1));
    }

    /** Generates the four calendar quarters of the year, named yyyy-Q1 to yyyy-Q4, each from the
     *  first day of its first month to the last day of its third, as the period form would add it.
     *  A quarter whose name is already a period, or whose days overlap a period, is left out; the
     *  others are still made. Returns those made. */
    @Transactional
    public List<Period> generateQuarters(String sheetId, String user, int year) {
        sheets.lock(sheetId, user);
        List<Period> made = new java.util.ArrayList<>();
        if (viewerOrArchived(sheetId, user)) {
            return made;
        }
        for (int q = 1; q <= 4; q++) {
            String name = String.format("%04d-Q%d", year, q);
            LocalDate first = LocalDate.of(year, 3 * q - 2, 1);
            LocalDate end = first.plusMonths(3).minusDays(1);
            if (periods.existsBySheetIdAndNameIgnoreCase(sheetId, name) || periods.overlaps(sheetId, first, end)) {
                continue;
            }
            Period saved = periods.saveAndFlush(new Period(sheetId, name, first, end));
            audit.recordChange("PERIOD_ADDED sheet=" + sheetId + " by=" + user + " period=" + saved.getName()
                    + " from=" + saved.getFromDate() + " to=" + saved.getToDate());
            made.add(saved);
        }
        return made;
    }

    /** Closes the period, fixing every pool member's cut for it as it stands now (see
     *  {@link net.officefloor.hq.app.pool.PoolCutFreezer}), and every person's due-total for it as it stands now (the due of their
     *  counted claims due by a day in it) and the period's due-total: their sum. Refused when the period is already closed. */
    @Transactional
    public Period close(String sheetId, String user, long id) {
        // Holds the sheet row so no claim in the period changes while its total is fixed.
        Sheet sheet = sheets.lock(sheetId, user);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        roles.requireAllowed(sheet, user, "close");
        if (period.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is already closed");
        }
        return closeNow(sheetId, user, period, false);
    }

    /** Soft-closes the period: fixes every person's due-total for it and its own as a close does,
     *  while claims due by a day in it may still be added and changed. Allowed to the roles that may close;
     *  refused when the period is already closed or soft-closed. */
    @Transactional
    public Period softClose(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        roles.requireAllowed(sheet, user, "close");
        if (period.isFixed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is already closed");
        }
        return softCloseNow(sheetId, user, period);
    }

    /** Soft-closes an open period (see {@link #softClose}) without the lock or role check: the caller
     *  has done them. Writes PERIOD_SOFT_CLOSED. */
    @Transactional
    public Period softCloseNow(String sheetId, String user, Period period) {
        period.softClose(rollup.dueBetweenByPerson(sheetId, period.getFromDate(), period.getToDate()));
        period.fixCarried(carriedByPerson(sheetId, period));
        BigDecimal total = period.getClosedTotal();
        Period saved = periods.saveAndFlush(period);
        cuts.freeze(sheetId, user, saved.getId());
        audit.recordChange("PERIOD_SOFT_CLOSED sheet=" + sheetId + " by=" + user + " period=" + saved.getName()
                + " total=" + total.toPlainString());
        return saved;
    }

    /** When the sheet's today changes, closes every open period whose to-date plus the sheet's grace
     *  days (blank: off) is before the new today, in order of their to-dates, as a close by hand would.
     *  A soft-closed period is not open: its fixed figures are left as they are. */
    @EventListener
    @Transactional
    public void onTodayChanged(SheetService.TodayChanged changed) {
        String sheetId = changed.sheetId();
        Sheet sheet = sheets.lock(sheetId, changed.user());
        Integer grace = sheet.getGraceDays();
        if (grace == null) {
            return;
        }
        List<Period> due = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> !p.isFixed() && p.getToDate().plusDays(grace).isBefore(changed.today()))
                .sorted(java.util.Comparator.comparing(Period::getToDate))
                .toList();
        for (Period period : due) {
            closeNow(sheetId, changed.user(), period, true);
        }
    }

    private Period closeNow(String sheetId, String user, Period period, boolean auto) {
        period.close(rollup.dueBetweenByPerson(sheetId, period.getFromDate(), period.getToDate()));
        period.fixCarried(carriedByPerson(sheetId, period));
        BigDecimal total = period.getClosedTotal();
        Period saved = periods.saveAndFlush(period);
        cuts.freeze(sheetId, user, saved.getId());
        audit.recordChange("PERIOD_CLOSED sheet=" + sheetId + " by=" + user + " period=" + saved.getName()
                + " total=" + total.toPlainString() + (auto ? " auto=yes" : ""));
        return saved;
    }

    /** Every person's carried figure for the period as it stands now (see
     *  {@link RollupService#carriedByPerson}): claims belonging to a period that ends before it starts,
     *  plus the person's opening balance for it. */
    private java.util.Map<Long, BigDecimal> carriedByPerson(String sheetId, Period period) {
        List<Period> earlier = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> p.getToDate().isBefore(period.getFromDate())).toList();
        java.util.Map<Long, BigDecimal> carried = rollup.carriedByPerson(sheetId, period.getToDate(),
                dueBy -> earlier.stream().anyMatch(p -> p.contains(dueBy)));
        // Each person's opening balance for the period adds to their carried figure.
        period.getPersonOpening().forEach((person, amount) -> {
            if (carried.containsKey(person)) {
                carried.merge(person, amount, BigDecimal::add);
            }
        });
        carried.replaceAll((person, c) -> c.setScale(2));
        return carried;
    }

    /** Reopens a closed period, making its due-total live again. Only a role the sheet's
     *  permission matrix allows may (by default a steward); refused (409) for anyone else, or when the period is not closed. */
    @Transactional
    public Period reopen(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        roles.requireAllowed(sheet, user, "reopen");
        if (!period.isFixed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is not closed");
        }
        if (period.isLocked()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is locked");
        }
        period.reopen();
        Period saved = periods.saveAndFlush(period);
        cuts.clear(saved.getId());
        audit.recordChange("PERIOD_REOPENED sheet=" + sheetId + " by=" + user + " period=" + saved.getName());
        return saved;
    }

    /** Locks (or unlocks) the period: a locked period cannot be reopened. Only a steward may;
     *  refused (409) for anyone else, or when the period is already locked (or not locked). */
    @Transactional
    public Period setLocked(String sheetId, String user, long id, boolean locked) {
        sheets.lock(sheetId, user);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may lock or unlock a period");
        }
        if (period.isLocked() == locked) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    locked ? "the period is already locked" : "the period is not locked");
        }
        period.setLocked(locked);
        Period saved = periods.saveAndFlush(period);
        audit.recordChange((locked ? "PERIOD_LOCKED" : "PERIOD_UNLOCKED") + " sheet=" + sheetId + " by=" + user
                + " period=" + saved.getName());
        return saved;
    }

    /** Refuses (409) a change to a claim whose due-by is inside one of the sheet's closed periods. The caller
     *  holds the sheet row locked, so no period closes between this check and its write. */
    @Transactional
    public void requireOpenOn(String sheetId, LocalDate date) {
        if (periods.closedOn(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim's due-by is in a closed period");
        }
    }

    /** Refuses (409) opening a claim of the person due by {@code dueBy} when its period caps each
     *  person's claims and the person already has that many OPEN or PENDING claims in it. The caller
     *  holds the sheet row locked, so no other claim opens between this check and its write. */
    @Transactional
    public void requireUnderCap(String sheetId, long personId, LocalDate dueBy, CapCounter counter) {
        java.util.Optional<Period> period = periods.periodOn(sheetId, dueBy);
        if (period.isEmpty() || period.get().getCap() == null) {
            return;
        }
        Period p = period.get();
        if (counter.openIn(personId, p.getFromDate(), p.getToDate()) >= p.getCap()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the person already has " + p.getCap() + " open claims in period " + p.getName());
        }
    }

    /** Counts a person's OPEN or PENDING claims due by a day from..to (both inclusive). */
    @FunctionalInterface
    public interface CapCounter {
        long openIn(long personId, LocalDate from, LocalDate to);
    }

    /** Whether the date falls inside one of the sheet's soft-closed periods. */
    @Transactional
    public boolean softClosedOn(String sheetId, LocalDate date) {
        return periods.periodOn(sheetId, date).map(Period::isSoftClosed).orElse(false);
    }

    /** The sheet's period whose dates contain the date, if any (periods never overlap). */
    @Transactional
    public java.util.Optional<Period> periodOn(String sheetId, LocalDate date) {
        return periods.periodOn(sheetId, date);
    }

    private static ResponseStatusException refused(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }
}
