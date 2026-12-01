package net.officefloor.hq.app.holiday;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;
    private final ClaimRepository claims;
    private final RollupService rollup;

    public HolidayService(HolidayRepository holidays, SheetService sheets, ViewerGuard viewers, Audit audit,
            ClaimRepository claims, RollupService rollup) {
        this.claims = claims;
        this.rollup = rollup;
        this.holidays = holidays;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** The sheet's holidays, by date. */
    @Transactional(readOnly = true)
    public List<Holiday> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return holidays.findBySheetIdOrderByDateAsc(sheetId);
    }

    /** Add a holiday; a date already on the list is refused. Every claim on the sheet that is not
     *  SETTLED or VOID and is due by the holiday or later has its due-by worked out again from its date,
     *  with the terms it was fixed with, over the holidays now on the sheet; HOLIDAY_ADDED is followed
     *  by the rollup lines when any figure moved. */
    @Transactional
    public Holiday add(String sheetId, String user, LocalDate date) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        if (holidays.existsBySheetIdAndDate(sheetId, date)) {
            throw new DuplicateHolidayException(sheetId, date);
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        Holiday holiday;
        try {
            holiday = holidays.saveAndFlush(new Holiday(sheetId, date));
        } catch (DataIntegrityViolationException raced) {
            throw new DuplicateHolidayException(sheetId, date);
        }
        refixDueBys(sheetId, date);
        audit.change("HOLIDAY_ADDED", sheetId, user, "date=" + date);
        rollup.record(sheetId, user, before);
        return holiday;
    }

    /** Re-fix the due-by of every claim not SETTLED or VOID (and not set directly by a steward) whose due-by is on or after `from`. */
    private void refixDueBys(String sheetId, LocalDate from) {
        Set<LocalDate> off = holidays.findBySheetIdOrderByDateAsc(sheetId).stream()
                .map(Holiday::getDate).collect(Collectors.toSet());
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                    || claim.isDueBySet() || claim.getTerms() == null || claim.getDueBy() == null || claim.getDueBy().isBefore(from)) {
                continue;
            }
            claim.refixDueBy(businessDaysAfter(claim.getDate(), claim.getTerms(), off));
        }
        claims.flush();
    }

    /** The `days`-th business day after the date: counting forward from the day after it, skipping
     *  every Saturday, Sunday and holiday on the sheet (now); the date itself when `days` is 0. */
    @Transactional(readOnly = true)
    public LocalDate businessDaysAfter(String sheetId, LocalDate date, int days) {
        Set<LocalDate> off = holidays.findBySheetIdOrderByDateAsc(sheetId).stream()
                .map(Holiday::getDate).collect(Collectors.toSet());
        return businessDaysAfter(date, days, off);
    }

    /** The `days`-th day after the date that is neither a Saturday, a Sunday nor one of the holidays. */
    public static LocalDate businessDaysAfter(LocalDate date, int days, Set<LocalDate> holidays) {
        LocalDate d = date;
        for (int left = days; left > 0; ) {
            d = d.plusDays(1);
            if (isBusinessDay(d, holidays)) {
                left--;
            }
        }
        return d;
    }

    /** Whether the day is neither a Saturday, a Sunday nor one of the holidays. */
    public static boolean isBusinessDay(LocalDate d, Set<LocalDate> holidays) {
        DayOfWeek w = d.getDayOfWeek();
        return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY && !holidays.contains(d);
    }
}
