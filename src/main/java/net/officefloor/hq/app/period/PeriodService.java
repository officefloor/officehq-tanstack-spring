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

    public PeriodService(PeriodRepository periods, SheetService sheets, Audit audit, RollupService rollup,
            RoleService roles) {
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
        Period saved = periods.saveAndFlush(new Period(sheetId, trimmed, start, to));
        audit.recordOnCommit("PERIOD_ADDED sheet=" + sheetId + " by=" + user
                + " period=" + saved.getName() + " from=" + saved.getFromDate() + " to=" + saved.getToDate());
        return saved;
    }

    /** Close a period, fixing its due-total as it stands now. Refused when it is already closed. */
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

    /** Close a period now: fix its due-total as it stands and audit it, with {@code tail} at the end. */
    private Period fix(String sheetId, String user, Period period, String tail) {
        period.close(rollup.dueByPersonBetween(sheetId, period.getFromDate(), period.getToDate()));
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
                .filter(p -> !p.isClosed())
                .filter(p -> p.getToDate().plusDays(changed.graceDays()).isBefore(changed.today()))
                .sorted(Comparator.comparing(Period::getToDate))
                .toList();
        for (Period period : due) {
            fix(changed.sheetId(), changed.user(), period, " auto=yes");
        }
    }

    /** Reopen a closed period, making its due-total live again. Only a role the permission matrix allows may (by default a steward); refused when
     *  the period is open. */
    @Transactional
    public Period reopen(String sheetId, String user, String name) {
        sheets.lock(sheetId, user);
        roles.requireAllowed(sheetId, user, Permission.REOPEN, "Your role may not reopen a period");
        Period period = periods.findBySheetIdAndName(sheetId, name.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        if (!period.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That period is not closed");
        }
        period.reopen();
        Period saved = periods.saveAndFlush(period);
        audit.recordOnCommit("PERIOD_REOPENED sheet=" + sheetId + " by=" + user + " period=" + saved.getName());
        return saved;
    }

    /** Refuse a change to a claim dated inside a closed period. */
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
