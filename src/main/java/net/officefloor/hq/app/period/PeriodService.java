package net.officefloor.hq.app.period;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.sheet.TodayChanged;
import org.springframework.context.event.EventListener;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;
    private final AccessService access;
    private final PeriodPersonTotalRepository personTotals;
    private final PeriodOpeningRepository openings;
    private final PeriodPoolCutRepository poolCuts;
    private final net.officefloor.hq.app.pool.PoolService pools;

    public PeriodService(PeriodRepository periods, SheetService sheets, EntityManager entityManager,
            ApplicationEventPublisher events, RollupService rollup, AccessService access,
            PeriodPersonTotalRepository personTotals, PeriodOpeningRepository openings,
            PeriodPoolCutRepository poolCuts, net.officefloor.hq.app.pool.PoolService pools) {
        this.poolCuts = poolCuts;
        this.pools = pools;
        this.openings = openings;
        this.personTotals = personTotals;
        this.access = access;
        this.rollup = rollup;
        this.periods = periods;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        sheets.get(sheetId);
        return periods.findBySheetIdOrderByFromDateAsc(sheetId);
    }

    /** The sheet's period the date falls in, if any. Runs in the caller's transaction. */
    /** Each closed period's fixed per-person carried figures, by period id then person id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, java.util.Map<Long, java.math.BigDecimal>> fixedPersonCarried(List<Period> list) {
        java.util.Map<Long, java.util.Map<Long, java.math.BigDecimal>> byPeriod = new java.util.HashMap<>();
        List<Long> ids = list.stream().filter(Period::isFixed).map(Period::getId).toList();
        if (ids.isEmpty()) {
            return byPeriod;
        }
        for (PeriodPersonTotal t : personTotals.findByPeriodIdIn(ids)) {
            byPeriod.computeIfAbsent(t.getPeriodId(), k -> new java.util.LinkedHashMap<>()).put(t.getPersonId(), t.getCarried());
        }
        return byPeriod;
    }

    /**
     * Each closed (or soft-closed) period's fixed pool cuts, by period id then member key
     * ({@code <poolId>:<personId>} or {@code <poolId>:pool:<name>}); a member without a cut then is missing.
     */
    @Transactional(readOnly = true)
    public java.util.Map<Long, java.util.Map<String, java.math.BigDecimal>> fixedPoolCuts(List<Period> list) {
        java.util.Map<Long, java.util.Map<String, java.math.BigDecimal>> byPeriod = new java.util.HashMap<>();
        List<Long> ids = list.stream().filter(Period::isFixed).map(Period::getId).toList();
        if (ids.isEmpty()) {
            return byPeriod;
        }
        for (PeriodPoolCut c : poolCuts.findByPeriodIdIn(ids)) {
            java.util.Map<String, java.math.BigDecimal> cuts =
                    byPeriod.computeIfAbsent(c.getPeriodId(), k -> new java.util.LinkedHashMap<>());
            if (c.getCut() != null) {
                cuts.put(c.key(), c.getCut());
            }
        }
        return byPeriod;
    }

    /** Each closed period's fixed per-person figures, by period id then person id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, java.util.Map<Long, java.math.BigDecimal>> fixedPersonTotals(List<Period> list) {
        java.util.Map<Long, java.util.Map<Long, java.math.BigDecimal>> byPeriod = new java.util.HashMap<>();
        List<Long> ids = list.stream().filter(Period::isFixed).map(Period::getId).toList();
        if (ids.isEmpty()) {
            return byPeriod;
        }
        for (PeriodPersonTotal t : personTotals.findByPeriodIdIn(ids)) {
            byPeriod.computeIfAbsent(t.getPeriodId(), k -> new java.util.LinkedHashMap<>()).put(t.getPersonId(), t.getTotal());
        }
        return byPeriod;
    }

    /** Each period's opening balances, by period id then person id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, java.util.Map<Long, java.math.BigDecimal>> openings(String sheetId) {
        java.util.Map<Long, java.util.Map<Long, java.math.BigDecimal>> byPeriod = new java.util.HashMap<>();
        for (PeriodOpening o : openings.findBySheetId(sheetId)) {
            byPeriod.computeIfAbsent(o.getPeriodId(), k -> new java.util.LinkedHashMap<>()).put(o.getPersonId(), o.getAmount());
        }
        return byPeriod;
    }

    @Transactional(readOnly = true)
    public java.util.Optional<Period> containing(String sheetId, LocalDate date) {
        return periods.findBySheetIdOrderByFromDateAsc(sheetId).stream().filter(p -> p.contains(date)).findFirst();
    }

    /**
     * Add a period; a missing from-date takes the sheet's today. Refused when the name is already used
     * on the sheet, the to-date is before the from-date, or it overlaps another period.
     */
    @Transactional
    public Period add(String sheetId, String name, LocalDate from, LocalDate to, Integer cap, String user) {
        // Lock the sheet so two periods added at once cannot both pass the overlap check.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        LocalDate start = from != null ? from : sheet.getToday();
        String trimmed = name.strip();
        if (cap != null && cap < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A period's claim cap must be a whole number above 0");
        }
        if (start == null || to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A period's to-date cannot be before its from-date");
        }
        if (!periods.findBySheetIdAndNameIgnoreCase(sheetId, trimmed).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Period name already in use");
        }
        if (periods.findBySheetIdOrderByFromDateAsc(sheetId).stream().anyMatch(p -> p.overlaps(start, to))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Periods cannot overlap");
        }
        Period period = new Period(sheetId, trimmed, start, to);
        period.setCap(cap);
        Period saved = periods.saveAndFlush(period);
        List<String> fields = new java.util.ArrayList<>(List.of(
                "period=" + saved.getName(), "from=" + saved.getFromDate(), "to=" + saved.getToDate()));
        if (saved.getCap() != null) {
            fields.add("cap=" + saved.getCap());
        }
        events.publishEvent(new AuditEvent("PERIOD_ADDED", sheetId, user.strip(), fields.toArray(String[]::new)));
        return saved;
    }

    /**
     * Generate one period per calendar month from the from-date's month to the to-date's month, each
     * running from the first to the last day of its month and named yyyy-mm, each written as
     * PERIOD_ADDED. A month whose name is already a period on the sheet, or whose days overlap one, is
     * left out. A missing from-date takes the sheet's today; a to-date before the from-date is refused.
     * Returns how many were made.
     */
    @Transactional
    public int generate(String sheetId, LocalDate from, LocalDate to, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        LocalDate start = from != null ? from : sheet.getToday();
        if (start == null || to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The to-date cannot be before the from-date");
        }
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromDateAsc(sheetId));
        int made = 0;
        java.time.YearMonth last = java.time.YearMonth.from(to);
        for (java.time.YearMonth m = java.time.YearMonth.from(start); !m.isAfter(last); m = m.plusMonths(1)) {
            String name = m.toString();
            LocalDate first = m.atDay(1);
            LocalDate end = m.atEndOfMonth();
            if (existing.stream().anyMatch(p -> p.getName().equalsIgnoreCase(name) || p.overlaps(first, end))) {
                continue;
            }
            Period saved = periods.saveAndFlush(new Period(sheetId, name, first, end));
            existing.add(saved);
            made++;
            events.publishEvent(new AuditEvent("PERIOD_ADDED", sheetId, user.strip(),
                    "period=" + saved.getName(), "from=" + saved.getFromDate(), "to=" + saved.getToDate()));
        }
        return made;
    }

    /**
     * Generate the twelve monthly periods of the fiscal year named FY{@code year} (the one whose first
     * day falls in that calendar year, starting on the first of the sheet's fiscal start month), exactly
     * as {@link #generate} does for its first to its last day. Returns how many were made.
     */
    @Transactional
    public int generateFiscalYear(String sheetId, int year, String user) {
        LocalDate first = LocalDate.of(year, sheets.get(sheetId).getFiscalStartMonth(), 1);
        return generate(sheetId, first, first.plusYears(1).minusDays(1), user);
    }

    /**
     * Generate the four calendar quarters of {@code year} as periods named yyyy-Q1 to yyyy-Q4, each added
     * as the period form would add it and written as PERIOD_ADDED. A quarter whose name is already a
     * period on the sheet, or whose days overlap one, is left out. Returns how many were made.
     */
    @Transactional
    public int generateQuarters(String sheetId, int year, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromDateAsc(sheetId));
        int made = 0;
        for (int q = 1; q <= 4; q++) {
            String name = year + "-Q" + q;
            LocalDate first = LocalDate.of(year, 3 * q - 2, 1);
            LocalDate end = first.plusMonths(3).minusDays(1);
            if (existing.stream().anyMatch(p -> p.getName().equalsIgnoreCase(name) || p.overlaps(first, end))) {
                continue;
            }
            Period saved = periods.saveAndFlush(new Period(sheetId, name, first, end));
            existing.add(saved);
            made++;
            events.publishEvent(new AuditEvent("PERIOD_ADDED", sheetId, user.strip(),
                    "period=" + saved.getName(), "from=" + saved.getFromDate(), "to=" + saved.getToDate()));
        }
        return made;
    }

    /** The fiscal year (FY<yyyy>) each period's from-date falls in, by period id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, String> fiscalYears(String sheetId, List<Period> list) {
        Sheet sheet = sheets.get(sheetId);
        java.util.Map<Long, String> out = new java.util.HashMap<>();
        for (Period p : list) {
            out.put(p.getId(), sheet.fiscalYearOf(p.getFromDate()));
        }
        return out;
    }

    /**
     * Close a period, fixing its due-total at this moment. Refused when the user's role may not close (the permission matrix), there is no such period on the
     * sheet, or it is already closed.
     */
    @Transactional
    public Period close(String sheetId, String name, String user) {
        // Lock the sheet so no claim change races the total being fixed (claim changes lock it too).
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        access.require(sheetId, user, "close");
        Period period = periods.findBySheetIdAndNameIgnoreCase(sheetId, name.strip()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        if (period.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The period is already closed");
        }
        return fix(sheetId, period, user, false, false);
    }

    /**
     * Soft-close a period: fix its due-total and each person's figure for it at this moment, while claims
     * dated inside it can still change. Refused as a close is, and when it is already soft-closed.
     */
    @Transactional
    public Period softClose(String sheetId, String name, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        access.require(sheetId, user, "close");
        Period period = periods.findBySheetIdAndNameIgnoreCase(sheetId, name.strip()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        if (period.isFixed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The period is already closed");
        }
        return fix(sheetId, period, user, false, true);
    }

    /**
     * Soft-close, as {@link #softClose} would, every given period that is still open (neither closed nor
     * soft-closed), in from-date order. Runs in the caller's transaction, which holds the sheet's lock.
     */
    void softCloseOpen(String sheetId, List<Period> given, String user) {
        List<Period> open = given.stream().filter(p -> !p.isFixed())
                .sorted(java.util.Comparator.comparing(Period::getFromDate)).toList();
        for (Period p : open) {
            fix(sheetId, p, user, false, true);
        }
    }

    /**
     * Once the sheet's today has changed, close every open (neither closed nor soft-closed) period whose to-date plus the sheet's grace
     * days is before the new today, in order of their to-dates, exactly as a close by hand would (its
     * audit line marked auto=yes). Nothing closes while the sheet has no grace days. Runs in the today
     * change's transaction.
     */
    @EventListener
    public void autoClose(TodayChanged changed) {
        Sheet sheet = sheets.get(changed.sheetId());
        Integer grace = sheet.getGraceDays();
        if (grace == null) {
            return;
        }
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        LocalDate today = sheet.getToday();
        List<Period> due = periods.findBySheetIdOrderByFromDateAsc(changed.sheetId()).stream()
                .filter(p -> !p.isFixed() && p.getToDate().plusDays(grace).isBefore(today))
                .sorted(java.util.Comparator.comparing(Period::getToDate))
                .toList();
        for (Period p : due) {
            fix(changed.sheetId(), p, changed.user(), true, false);
        }
    }

    /**
     * Close (or soft-close) the period, fixing its and each person's due-total now (afresh, for a
     * soft-closed period being closed), and write PERIOD_CLOSED (or PERIOD_SOFT_CLOSED).
     */
    private Period fix(String sheetId, Period period, String user, boolean auto, boolean soft) {
        if (period.isSoftClosed()) {
            personTotals.deleteByPeriodId(period.getId());
            personTotals.flush();
        }
        poolCuts.deleteByPeriodId(period.getId());
        poolCuts.flush();
        // Fix every person's figure for the period too; the period's total is their sum.
        java.util.Map<Long, java.math.BigDecimal> figures =
                rollup.personDueTotals(sheetId, period.getFromDate(), period.getToDate());
        // And every person's carried figure for it.
        List<LocalDate[]> ranges = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .map(p -> new LocalDate[] {p.getFromDate(), p.getToDate()}).toList();
        java.util.Map<Long, java.math.BigDecimal> carried =
                new java.util.HashMap<>(rollup.personCarried(sheetId, period.getFromDate(), period.getToDate(), ranges));
        // Opening balances pasted for the period count into the carried figure.
        for (PeriodOpening o : openings.findByPeriodId(period.getId())) {
            carried.computeIfPresent(o.getPersonId(), (k, v) -> v.add(o.getAmount()).setScale(2));
        }
        java.math.BigDecimal total =
                figures.values().stream().reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add).setScale(2);
        if (soft) {
            period.softClose(total);
        } else {
            period.close(total);
        }
        Period saved = periods.saveAndFlush(period);
        figures.forEach((personId, figure) ->
                personTotals.save(new PeriodPersonTotal(saved.getId(), personId, figure,
                        carried.getOrDefault(personId, java.math.BigDecimal.ZERO.setScale(2)))));
        personTotals.flush();
        // Every pool member's cut as it stands at this moment, fixed for the period.
        for (net.officefloor.hq.app.pool.PoolService.MemberCut c : pools.currentCuts(sheetId)) {
            poolCuts.save(new PeriodPoolCut(saved.getId(), c.poolId(), c.personId(), c.memberPool(), c.cut()));
        }
        poolCuts.flush();
        String closedTotal = "total=" + saved.getClosedTotal().toPlainString();
        if (soft) {
            events.publishEvent(new AuditEvent("PERIOD_SOFT_CLOSED", sheetId, user.strip(),
                    "period=" + saved.getName(), closedTotal));
        } else if (auto) {
            events.publishEvent(new AuditEvent("PERIOD_CLOSED", sheetId, user.strip(),
                    "period=" + saved.getName(), closedTotal, "auto=yes"));
        } else {
            events.publishEvent(new AuditEvent("PERIOD_CLOSED", sheetId, user.strip(),
                    "period=" + saved.getName(), closedTotal));
        }
        return saved;
    }

    /**
     * Reopen a closed or soft-closed period, making its due-total live again. Refused when the user's role may not reopen (the permission matrix),
     * there is no such period on the sheet, or it is not closed.
     */
    @Transactional
    public Period reopen(String sheetId, String name, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        access.require(sheetId, user, "reopen");
        Period period = periods.findBySheetIdAndNameIgnoreCase(sheetId, name.strip()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        if (!period.isFixed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The period is not closed");
        }
        if (period.isLocked()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The period is locked: unlock it first");
        }
        period.reopen();
        personTotals.deleteByPeriodId(period.getId());
        poolCuts.deleteByPeriodId(period.getId());
        Period saved = periods.saveAndFlush(period);
        events.publishEvent(new AuditEvent("PERIOD_REOPENED", sheetId, user.strip(), "period=" + saved.getName()));
        return saved;
    }

    /**
     * Lock (or unlock) a period, writing PERIOD_LOCKED (or PERIOD_UNLOCKED). Refused unless the user acts
     * as a steward on the sheet, there is no such period, or it is already locked (or not locked).
     */
    @Transactional
    public Period setLocked(String sheetId, String name, boolean lock, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (access.roleOf(sheetId, user) != net.officefloor.hq.app.access.Role.steward) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only a steward may " + (lock ? "lock" : "unlock") + " a period");
        }
        Period period = periods.findBySheetIdAndNameIgnoreCase(sheetId, name.strip()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        if (period.isLocked() == lock) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    lock ? "The period is already locked" : "The period is not locked");
        }
        period.setLocked(lock);
        Period saved = periods.saveAndFlush(period);
        events.publishEvent(new AuditEvent(lock ? "PERIOD_LOCKED" : "PERIOD_UNLOCKED", sheetId, user.strip(),
                "period=" + saved.getName()));
        return saved;
    }

    /**
     * Refuse a claim change when any of the dates (a claim's due-by, which decides its period) falls inside a closed period. Runs in the
     * caller's transaction, and locks the sheet so a period cannot close while the change is made.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireOpen(String sheetId, LocalDate... dates) {
        entityManager.lock(sheets.get(sheetId), LockModeType.PESSIMISTIC_WRITE);
        for (Period p : periods.findBySheetIdAndClosedTrue(sheetId)) {
            for (LocalDate d : dates) {
                if (p.contains(d)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "No claim due inside the closed period " + p.getName() + " can change");
                }
            }
        }
    }
}
