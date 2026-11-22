package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Action;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.pool.PoolService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Closes a period, fixing its due-total, every person's due-total and carried figure, and every
 * pool member's cut for it at that moment; reopening makes them live again.
 */
@Service
public class PeriodCloseService {

    private final PeriodService periods;
    private final PeriodRepository repository;
    private final PeriodPersonTotalRepository personTotals;
    private final DueService dues;
    private final PoolService pools;
    private final SheetService sheets;
    private final AccessService access;
    private final Audit audit;

    public PeriodCloseService(PeriodService periods, PeriodRepository repository,
            PeriodPersonTotalRepository personTotals, DueService dues, PoolService pools,
            SheetService sheets, AccessService access, Audit audit) {
        this.pools = pools;
        this.access = access;
        this.periods = periods;
        this.repository = repository;
        this.personTotals = personTotals;
        this.dues = dues;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Closes the period, fixing its due-total; refused when it is already closed. Writes PERIOD_CLOSED. */
    @Transactional
    public Period close(String sheet, String user, String name) {
        sheets.lock(sheet);
        Period period = periods.require(sheet, name);
        if (!access.may(sheet, user, Action.close)) {
            throw new PeriodRefusedException("A " + access.roleOf(sheet, user) + " may not close the period " + name);
        }
        if (period.isClosed()) {
            throw new PeriodRefusedException("The period " + name + " is already closed");
        }
        fix(sheet, user, period, "", false);
        return period;
    }

    /**
     * Soft-closes the period, fixing its due-total and every person's for it while its claims can
     * still change; refused when the user's role may not close or it is already closed or
     * soft-closed. Writes PERIOD_SOFT_CLOSED.
     */
    @Transactional
    public Period softClose(String sheet, String user, String name) {
        sheets.lock(sheet);
        Period period = periods.require(sheet, name);
        if (!access.may(sheet, user, Action.close)) {
            throw new PeriodRefusedException("A " + access.roleOf(sheet, user) + " may not close the period " + name);
        }
        if (period.isFixed()) {
            throw new PeriodRefusedException("The period " + name + " is already closed");
        }
        fix(sheet, user, period, "", true);
        return period;
    }

    /**
     * Soft-closes, in order of their from-dates, every one of the given periods that is still open
     * (neither closed nor soft-closed), each exactly as a soft close by hand, writing
     * PERIOD_SOFT_CLOSED. Used by the rollover for the old fiscal year's periods.
     */
    @Transactional
    public void softCloseOpen(String sheet, String user, List<Period> toClose) {
        sheets.lock(sheet);
        List<Period> open = toClose.stream().filter(p -> !p.isFixed())
                .sorted(Comparator.comparing(Period::getFrom)).toList();
        for (Period p : open) {
            fix(sheet, user, p, "", true);
        }
    }

    /**
     * Closes, in order of their to-dates, every open period whose to-date plus the sheet's grace
     * days is before the sheet's today, each exactly as a close by hand, writing PERIOD_CLOSED with
     * auto=yes at its end. Nothing when the grace days are blank.
     */
    @Transactional
    public void autoClose(String sheet, String user) {
        sheets.lock(sheet);
        Integer grace = sheets.graceDays(sheet);
        if (grace == null) {
            return;
        }
        LocalDate today = sheets.today(sheet);
        List<Period> due = repository.findBySheetIdOrderByFromAsc(sheet).stream()
                .filter(p -> !p.isFixed() && p.getTo().plusDays(grace).isBefore(today))
                .sorted(Comparator.comparing(Period::getTo)).toList();
        for (Period p : due) {
            fix(sheet, user, p, " auto=yes", false);
        }
    }

    /**
     * Fixes (afresh) the period's due-total and every person's for it, closing or soft-closing it;
     * writes PERIOD_CLOSED or PERIOD_SOFT_CLOSED.
     */
    private void fix(String sheet, String user, Period period, String suffix, boolean soft) {
        String name = period.getName();
        if (period.isFixed()) {
            // A soft-closed period being closed: its figures are worked out live again, then fixed.
            personTotals.deleteByPeriodId(period.getId());
            pools.unfixCuts(period.getId());
            period.reopen();
            personTotals.flush();
            repository.flush();
        }
        pools.fixCuts(sheet, period.getId());
        DueService.Dues due = dues.dues(sheet);
        BigDecimal total = due.periods().getOrDefault(name, BigDecimal.ZERO).setScale(2);
        due.peoplePeriods().forEach((person, byPeriod) -> {
            Map<String, BigDecimal> carried = due.peopleCarried().get(person);
            BigDecimal carry = carried == null ? BigDecimal.ZERO : carried.getOrDefault(name, BigDecimal.ZERO);
            personTotals.save(new PeriodPersonTotal(period.getId(), person,
                    byPeriod.getOrDefault(name, BigDecimal.ZERO).setScale(2), carry.setScale(2)));
        });
        if (soft) {
            period.softClose(total);
        } else {
            period.close(total);
        }
        personTotals.flush();
        repository.flush();
        audit.recordOnCommit((soft ? "PERIOD_SOFT_CLOSED" : "PERIOD_CLOSED") + " sheet=" + sheet + " by=" + user.strip() + " period=" + name
                + " total=" + total.toPlainString() + suffix);
    }

    /**
     * Reopens a closed period, making its due-total live again; refused when the user's role may
     * not reopen (by default only a steward may) or the period is not closed. Writes PERIOD_REOPENED.
     */
    @Transactional
    public Period reopen(String sheet, String user, String name) {
        sheets.lock(sheet);
        Period period = periods.require(sheet, name);
        if (!access.may(sheet, user, Action.reopen)) {
            throw new PeriodRefusedException("A " + access.roleOf(sheet, user) + " may not reopen the period " + name);
        }
        if (period.isLocked()) {
            throw new PeriodRefusedException("The period " + name + " is locked");
        }
        if (!period.isFixed()) {
            throw new PeriodRefusedException("The period " + name + " is not closed");
        }
        personTotals.deleteByPeriodId(period.getId());
        pools.unfixCuts(period.getId());
        period.reopen();
        personTotals.flush();
        repository.flush();
        audit.recordOnCommit("PERIOD_REOPENED sheet=" + sheet + " by=" + user.strip() + " period=" + name);
        return period;
    }

    /**
     * Locks (or unlocks) the period; refused unless the user is a steward, or when it is already
     * locked (or not locked). Writes PERIOD_LOCKED or PERIOD_UNLOCKED.
     */
    @Transactional
    public Period lock(String sheet, String user, String name, boolean lock) {
        sheets.lock(sheet);
        Period period = periods.require(sheet, name);
        if (!access.isSteward(sheet, user)) {
            throw new PeriodRefusedException("Only a steward may " + (lock ? "lock" : "unlock") + " the period " + name);
        }
        if (period.isLocked() == lock) {
            throw new PeriodRefusedException("The period " + name + (lock ? " is already locked" : " is not locked"));
        }
        period.setLocked(lock);
        repository.flush();
        audit.recordOnCommit((lock ? "PERIOD_LOCKED" : "PERIOD_UNLOCKED") + " sheet=" + sheet + " by=" + user.strip()
                + " period=" + name);
        return period;
    }
}
