package net.officefloor.hq.app.holiday;

import java.time.DayOfWeek;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's holidays, each date at most once. A claim's due-by, when fixed at its creation,
 * counts business days, skipping weekends and the holidays on the sheet then (see
 * {@link #businessDaysAfter}). Adding a holiday re-fixes the due-by of every claim on the sheet that
 * is neither SETTLED nor VOID and whose due-by is on or after it: worked out again from the claim's
 * date, with the terms it was fixed with, over the holidays now on the sheet. Figures that move are
 * recorded after HOLIDAY_ADDED like any other change.
 */
@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final Audit audit;
    private final ClaimRepository claims;
    private final RollupService rollup;

    public HolidayService(HolidayRepository holidays, SheetService sheets, Audit audit,
                          ClaimRepository claims, RollupService rollup) {
        this.holidays = holidays;
        this.sheets = sheets;
        this.audit = audit;
        this.claims = claims;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public List<Holiday> list(String sheetId) {
        sheets.get(sheetId);
        return holidays.findBySheetIdOrderByDateAsc(sheetId);
    }

    /** Adds a holiday; a date already on the list is refused. */
    @Transactional
    public Holiday add(String sheetId, String user, LocalDate date) {
        sheets.lock(sheetId);
        if (holidays.existsBySheetIdAndDate(sheetId, date)) {
            throw new DuplicateHolidayException(date + " is already a holiday");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Holiday saved = holidays.saveAndFlush(new Holiday(sheetId, date));
        Set<LocalDate> days = holidays.findBySheetIdOrderByDateAsc(sheetId).stream()
                .map(Holiday::getDate).collect(Collectors.toSet());
        for (Claim c : claims.findBySheetIdOrderByListedDescIdDesc(sheetId)) {
            if (c.getStatus() == ClaimStatus.SETTLED || c.getStatus() == ClaimStatus.VOID
                    || c.getTerms() == null || c.getDueBy().isBefore(date)) {
                continue;
            }
            LocalDate due = businessDaysAfter(days, c.getDate(), c.getTerms());
            if (!due.equals(c.getDueBy())) {
                c.setDueBy(due);
            }
        }
        claims.flush();
        audit.recordOnCommit("HOLIDAY_ADDED sheet=" + sheetId + " by=" + user.strip() + " date=" + date);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * The {@code terms}-th business day after {@code date}: counting forward from the day after it,
     * skipping every Saturday, Sunday and holiday on the sheet (those on it now). Terms of 0 give the
     * date itself.
     */
    @Transactional(readOnly = true)
    public LocalDate businessDaysAfter(String sheetId, LocalDate date, int terms) {
        Set<LocalDate> days = holidays.findBySheetIdOrderByDateAsc(sheetId).stream()
                .map(Holiday::getDate).collect(Collectors.toSet());
        return businessDaysAfter(days, date, terms);
    }

    /** The {@code terms}-th day after {@code date} that is neither a weekend day nor one of {@code holidays}. */
    public static LocalDate businessDaysAfter(Set<LocalDate> holidays, LocalDate date, int terms) {
        LocalDate d = date;
        int left = terms;
        while (left > 0) {
            d = d.plusDays(1);
            if (isBusinessDay(holidays, d)) {
                left--;
            }
        }
        return d;
    }

    private static boolean isBusinessDay(Set<LocalDate> holidays, LocalDate d) {
        DayOfWeek dow = d.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !holidays.contains(d);
    }
}
