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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The holidays on each sheet. */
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

    @Transactional(readOnly = true)
    public List<Holiday> list(String sheetId) {
        return holidays.findBySheetIdOrderByDateAsc(sheetId);
    }

    /**
     * Add a holiday to the sheet; a date already on its list is refused. Audited as HOLIDAY_ADDED. Every claim on
     * the sheet that is not SETTLED or VOID and whose due-by is on or after the new holiday has its due-by worked
     * out again from its date, with the terms it was fixed with, over the holidays now on the sheet; the ROLLUP and
     * TOTALS lines follow when any figure moved. A due-by a steward set directly stays as set.
     */
    @Transactional
    public Holiday add(String sheetId, String user, LocalDate date) {
        sheets.lock(sheetId, user);
        if (holidays.existsBySheetIdAndDate(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That date is already a holiday");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Holiday saved = holidays.saveAndFlush(new Holiday(sheetId, date));
        Set<LocalDate> days = holidayDates(sheetId);
        for (Claim claim : claims.findBySheetIdOrderByListSeqDescIdDesc(sheetId)) {
            if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                    || claim.getStatus() == ClaimStatus.DELETED || claim.isDueBySet()
                    || claim.getDueBy() == null || claim.getDueBy().isBefore(date)) {
                continue;
            }
            int terms = claim.getTerms() != null ? claim.getTerms()
                    : businessDaysBetween(claim.getDate(), claim.getDueBy(), days);
            LocalDate dueBy = businessDaysAfter(claim.getDate(), terms, days);
            if (!dueBy.equals(claim.getDueBy())) {
                claim.setDueBy(dueBy);
                claims.save(claim);
            }
        }
        claims.flush();
        audit.recordOnCommit("HOLIDAY_ADDED sheet=" + sheetId + " by=" + user + " date=" + date);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** A claim's due-by: the terms-th business day after its date, counting forward from the day after
     *  and skipping every Saturday, Sunday and holiday on the sheet now; terms of 0 is the date itself. */
    @Transactional(readOnly = true)
    public LocalDate dueBy(String sheetId, LocalDate date, int terms) {
        return businessDaysAfter(date, terms, holidayDates(sheetId));
    }

    private Set<LocalDate> holidayDates(String sheetId) {
        return holidays.findBySheetIdOrderByDateAsc(sheetId).stream()
                .map(Holiday::getDate).collect(Collectors.toSet());
    }

    /** The terms-th business day after a date (not a Saturday, Sunday or one of the holidays). */
    public static LocalDate businessDaysAfter(LocalDate date, int terms, Set<LocalDate> holidays) {
        LocalDate d = date;
        for (int left = terms; left > 0; ) {
            d = d.plusDays(1);
            if (isBusinessDay(d, holidays)) {
                left--;
            }
        }
        return d;
    }

    /** How many business days fall after {@code from}, up to and including {@code to}. */
    public static int businessDaysBetween(LocalDate from, LocalDate to, Set<LocalDate> holidays) {
        int n = 0;
        for (LocalDate d = from.plusDays(1); !d.isAfter(to); d = d.plusDays(1)) {
            if (isBusinessDay(d, holidays)) {
                n++;
            }
        }
        return n;
    }

    public static boolean isBusinessDay(LocalDate d, Set<LocalDate> holidays) {
        DayOfWeek w = d.getDayOfWeek();
        return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY && !holidays.contains(d);
    }
}
