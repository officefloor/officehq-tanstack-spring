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

    public PeriodService(PeriodRepository periods, SheetService sheets, Audit audit, RollupService rollup,
            RoleService roles) {
        this.roles = roles;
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
        // Holds the sheet row until the transaction ends, so two users adding periods at once
        // cannot both pass the overlap check.
        sheets.lock(sheetId, user);
        String trimmed = name.strip();
        LocalDate start = from != null ? from : sheets.today(sheetId, user);
        if (start.isAfter(to)) {
            throw refused("a period's from-date must be on or before its to-date");
        }
        if (periods.existsBySheetIdAndNameIgnoreCase(sheetId, trimmed)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a period of that name is already on the sheet");
        }
        if (periods.overlaps(sheetId, start, to)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period overlaps another");
        }
        Period saved;
        try {
            saved = periods.saveAndFlush(new Period(sheetId, trimmed, start, to));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "period added meanwhile; try again");
        }
        audit.recordChange("PERIOD_ADDED sheet=" + sheetId + " by=" + user + " period=" + saved.getName()
                + " from=" + saved.getFromDate() + " to=" + saved.getToDate());
        return saved;
    }

    /** Closes the period, fixing every person's due-total for it as it stands now (the due of their
     *  counted claims dated in it) and the period's due-total: their sum. Refused when the period is already closed. */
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

    /** When the sheet's today changes, closes every open period whose to-date plus the sheet's grace
     *  days (blank: off) is before the new today, in order of their to-dates, as a close by hand would. */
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
                .filter(p -> !p.isClosed() && p.getToDate().plusDays(grace).isBefore(changed.today()))
                .sorted(java.util.Comparator.comparing(Period::getToDate))
                .toList();
        for (Period period : due) {
            closeNow(sheetId, changed.user(), period, true);
        }
    }

    private Period closeNow(String sheetId, String user, Period period, boolean auto) {
        period.close(rollup.dueBetweenByPerson(sheetId, period.getFromDate(), period.getToDate()));
        BigDecimal total = period.getClosedTotal();
        Period saved = periods.saveAndFlush(period);
        audit.recordChange("PERIOD_CLOSED sheet=" + sheetId + " by=" + user + " period=" + saved.getName()
                + " total=" + total.toPlainString() + (auto ? " auto=yes" : ""));
        return saved;
    }

    /** Reopens a closed period, making its due-total live again. Only a role the sheet's
     *  permission matrix allows may (by default a steward); refused (409) for anyone else, or when the period is not closed. */
    @Transactional
    public Period reopen(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        roles.requireAllowed(sheet, user, "reopen");
        if (!period.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is not closed");
        }
        period.reopen();
        Period saved = periods.saveAndFlush(period);
        audit.recordChange("PERIOD_REOPENED sheet=" + sheetId + " by=" + user + " period=" + saved.getName());
        return saved;
    }

    /** Refuses (409) a change to a claim dated inside one of the sheet's closed periods. The caller
     *  holds the sheet row locked, so no period closes between this check and its write. */
    @Transactional
    public void requireOpenOn(String sheetId, LocalDate date) {
        if (periods.closedOn(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim's date is in a closed period");
        }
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
