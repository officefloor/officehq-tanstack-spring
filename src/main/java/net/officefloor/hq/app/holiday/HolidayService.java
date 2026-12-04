package net.officefloor.hq.app.holiday;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** A sheet's holidays, and counting business days past them. */
@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final Audit audit;
    private final ClaimRepository claims;
    private final RollupService rollup;

    public HolidayService(HolidayRepository holidays, SheetService sheets, SheetRepository sheetRows, Audit audit,
            ClaimRepository claims, RollupService rollup) {
        this.holidays = holidays;
        this.claims = claims;
        this.rollup = rollup;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /** The sheet's holidays, by date. */
    @Transactional
    public List<Holiday> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return holidays.findBySheetIdOrderByDayAsc(sheetId);
    }

    /**
     * Add a holiday; refused (409) when the date is already on the sheet's list. Every claim on the
     * sheet that is not SETTLED or VOID and whose due-by is on or after the new holiday has its due-by
     * worked out again from its date, with the terms it was fixed with, over the holidays now on the
     * sheet; HOLIDAY_ADDED is followed by the rollup lines when any figure moved.
     */
    @Transactional
    public Holiday add(String sheetId, String user, LocalDate day) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        if (holidays.existsBySheetIdAndDay(sheetId, day)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That date is already a holiday.");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Holiday saved;
        try {
            saved = holidays.saveAndFlush(new Holiday(sheetId, day));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That date is already a holiday.");
        }
        refixDueBys(sheetId, day);
        audit.change("HOLIDAY_ADDED", sheetId, user, "date=" + saved.getDay());
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Re-fix the due-by of each live claim whose due-by is on or after a newly added holiday. */
    private void refixDueBys(String sheetId, LocalDate holiday) {
        Set<LocalDate> days = holidayDays(sheetId);
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            if (c.getStatus() == ClaimStatus.SETTLED || c.getStatus() == ClaimStatus.VOID
                    || c.getDueTerms() == null || c.getDueBy().isBefore(holiday)) {
                continue;
            }
            LocalDate worked = BusinessDays.after(c.getDate(), c.getDueTerms(), days);
            if (!worked.equals(c.getDueBy())) {
                c.refixDueBy(worked);
            }
        }
        claims.flush();
    }

    private Set<LocalDate> holidayDays(String sheetId) {
        Set<LocalDate> days = new HashSet<>();
        for (Holiday h : holidays.findBySheetIdOrderByDayAsc(sheetId)) {
            days.add(h.getDay());
        }
        return days;
    }

    /** The terms-th business day after a date, skipping Saturdays, Sundays and the sheet's holidays. */
    public LocalDate businessDaysAfter(String sheetId, LocalDate date, int terms) {
        return BusinessDays.after(date, terms, holidayDays(sheetId));
    }
}
