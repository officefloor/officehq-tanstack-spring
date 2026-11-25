package net.officefloor.hq.app.holiday;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's holidays, and counting business days past them. */
@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final Audit audit;
    private final ClaimRepository claims;
    private final RollupService rollup;

    public HolidayService(HolidayRepository holidays, SheetService sheets, Audit audit, ClaimRepository claims,
            RollupService rollup) {
        this.holidays = holidays;
        this.sheets = sheets;
        this.audit = audit;
        this.claims = claims;
        this.rollup = rollup;
    }

    @Transactional
    public List<Holiday> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return holidays.findBySheetIdOrderByDateAsc(sheetId);
    }

    /** Adds a holiday; refused (409) when the date is already on the sheet's list. Every claim not
     *  SETTLED or VOID, and whose due-by a steward did not set directly, whose due-by is on or after the holiday has its due-by worked out again from
     *  its date, with the terms it was fixed with, over the holidays now on the sheet; followed by
     *  how that moved the rollup. */
    @Transactional
    public Holiday add(String sheetId, String user, LocalDate date) {
        // Holds the sheet row, so two users adding the same date cannot both pass the check.
        sheets.lock(sheetId, user);
        if (holidays.existsBySheetIdAndDate(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that date is already a holiday");
        }
        Holiday saved;
        try {
            saved = holidays.saveAndFlush(new Holiday(sheetId, date));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "holiday added meanwhile; try again");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Set<LocalDate> days = holidays.findBySheetIdOrderByDateAsc(sheetId).stream()
                .map(Holiday::getDate).collect(Collectors.toSet());
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                    || claim.isDueBySet() || claim.getDueBy().isBefore(date)) {
                continue;
            }
            LocalDate refixed = businessDayAfter(claim.getDate(), claim.getTerms(), days);
            if (!refixed.equals(claim.getDueBy())) {
                claim.setDueBy(refixed);
                claims.save(claim);
            }
        }
        claims.flush();
        audit.recordChange("HOLIDAY_ADDED sheet=" + sheetId + " by=" + user + " date=" + saved.getDate());
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** The {@code terms}-th business day after the date, by the sheet's holidays now (see
     *  {@link #businessDayAfter(LocalDate, int, Set)}). */
    public LocalDate businessDayAfter(String sheetId, LocalDate date, int terms) {
        Set<LocalDate> days = holidays.findBySheetIdOrderByDateAsc(sheetId).stream()
                .map(Holiday::getDate).collect(Collectors.toSet());
        return businessDayAfter(date, terms, days);
    }

    /** The {@code terms}-th business day after the date: counting forward from the day after it,
     *  skipping every Saturday, Sunday and holiday. Terms of 0 give the date itself. */
    public static LocalDate businessDayAfter(LocalDate date, int terms, Set<LocalDate> holidays) {
        LocalDate d = date;
        int counted = 0;
        while (counted < terms) {
            d = d.plusDays(1);
            if (isBusinessDay(d, holidays)) {
                counted++;
            }
        }
        return d;
    }

    /** Whether the date is neither a Saturday, a Sunday nor one of the holidays. */
    public static boolean isBusinessDay(LocalDate d, Set<LocalDate> holidays) {
        java.time.DayOfWeek w = d.getDayOfWeek();
        return w != java.time.DayOfWeek.SATURDAY && w != java.time.DayOfWeek.SUNDAY && !holidays.contains(d);
    }
}
