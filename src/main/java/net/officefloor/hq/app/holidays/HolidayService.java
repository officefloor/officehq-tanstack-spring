package net.officefloor.hq.app.holidays;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's holidays. A date already on the list is refused (409), a bad date 400. A claim's
 * due-by, fixed when it is created, counts business days past the weekends and the holidays on the
 * sheet then ({@link #businessDaysAfter}). Adding a holiday re-fixes the due-by of every claim on
 * the sheet that is not SETTLED or VOID and whose due-by is on or after the new holiday: worked out
 * again from the claim's date, with the terms it was fixed with, over the holidays now on the sheet;
 * HOLIDAY_ADDED is followed by the rollup lines when any figure moved.
 */
@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final Audit audit;
    private final ClaimRepository claims;
    private final Rollup rollup;

    public HolidayService(HolidayRepository holidays, SheetService sheets, Audit audit, ClaimRepository claims,
            Rollup rollup) {
        this.holidays = holidays;
        this.sheets = sheets;
        this.audit = audit;
        this.claims = claims;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public List<HolidayView> views(String sheetId) {
        return holidays.findBySheetIdOrderByDayAsc(sheetId).stream().map(HolidayView::of).toList();
    }

    @Transactional
    public Holiday add(String sheetId, String user, String date) {
        LocalDate day;
        try {
            day = LocalDate.parse(date.strip());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bad date");
        }
        // the sheet stays locked until this transaction ends, so the same date added twice at once
        // is checked one after the other
        sheets.lock(sheetId);
        if (holidays.existsBySheetIdAndDay(sheetId, day)) {
            throw alreadyListed();
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Holiday added;
        try {
            added = holidays.saveAndFlush(new Holiday(sheetId, day));
        } catch (DataIntegrityViolationException raced) {
            throw alreadyListed();
        }
        audit.recordOnCommit("HOLIDAY_ADDED sheet=" + sheetId + " by=" + user + " date=" + added.getDay());
        refix(sheetId, day);
        rollup.recordChanges(sheetId, user, before);
        return added;
    }

    /**
     * Works out again the due-by of each claim on the sheet that is not SETTLED or VOID and whose
     * due-by is on or after the holiday: from its date, with the terms it was fixed with, over the
     * holidays now on the sheet.
     */
    private void refix(String sheetId, LocalDate holiday) {
        Set<LocalDate> off = holidays.findBySheetIdOrderByDayAsc(sheetId).stream()
                .map(Holiday::getDay).collect(Collectors.toSet());
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                    || claim.getDueBy() == null || claim.getDueBy().isBefore(holiday) || claim.isDueBySet()) {
                continue;
            }
            int terms = claim.getTerms() != null ? claim.getTerms() : termsBetween(without(off, holiday), claim);
            LocalDate dueBy = businessDaysAfter(off, claim.getDate(), terms);
            if (!dueBy.equals(claim.getDueBy())) {
                claim.setDueBy(dueBy);
                claims.save(claim);
            }
        }
        claims.flush();
    }

    private static Set<LocalDate> without(Set<LocalDate> off, LocalDate day) {
        Set<LocalDate> rest = new java.util.HashSet<>(off);
        rest.remove(day);
        return rest;
    }

    /** The business days from the claim's date to its due-by, over the holidays given. */
    private static int termsBetween(Set<LocalDate> off, Claim claim) {
        int terms = 0;
        for (LocalDate d = claim.getDate().plusDays(1); !d.isAfter(claim.getDueBy()); d = d.plusDays(1)) {
            if (isBusinessDay(off, d)) {
                terms++;
            }
        }
        return terms;
    }

    /**
     * The {@code days}-th business day after the date: counting forward from the day after it,
     * skipping every Saturday, Sunday and holiday on the sheet; the date itself for 0 days.
     */
    @Transactional(readOnly = true)
    public LocalDate businessDaysAfter(String sheetId, LocalDate date, int days) {
        Set<LocalDate> off = holidays.findBySheetIdOrderByDayAsc(sheetId).stream()
                .map(Holiday::getDay).collect(Collectors.toSet());
        return businessDaysAfter(off, date, days);
    }

    /** The {@code days}-th business day after the date, skipping weekends and the given holidays. */
    public static LocalDate businessDaysAfter(Set<LocalDate> holidays, LocalDate date, int days) {
        LocalDate d = date;
        int left = days;
        while (left > 0) {
            d = d.plusDays(1);
            if (isBusinessDay(holidays, d)) {
                left--;
            }
        }
        return d;
    }

    /** Whether the day is neither a Saturday, a Sunday nor one of the holidays. */
    public static boolean isBusinessDay(Set<LocalDate> holidays, LocalDate day) {
        DayOfWeek dow = day.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !holidays.contains(day);
    }

    private static ResponseStatusException alreadyListed() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "date already a holiday");
    }
}
