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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's holidays. A claim's due-by, when fixed at creation, counts business days: it skips
 * weekends and the holidays on the sheet then. Adding a holiday re-fixes the due-by of every claim
 * that is not SETTLED or VOID and whose due-by is on or after the new holiday: worked out again from
 * its date, with the terms it was fixed with, over the holidays now on the sheet. When a figure moves
 * as a result, the rollup lines follow HOLIDAY_ADDED.
 */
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

    /** A sheet's holidays, by date. */
    @Transactional(readOnly = true)
    public List<Holiday> list(String sheetId) {
        return holidays.findBySheetIdOrderByDateAsc(sheetId);
    }

    /** Add a holiday to the sheet; a date already on the list is refused (409). */
    @Transactional
    public Holiday add(String sheetId, LocalDate date, String by) {
        sheets.load(sheetId);
        if (holidays.existsBySheetIdAndDate(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, date + " is already a holiday");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        RollupService.Late late = rollup.late(sheetId);
        Holiday saved = holidays.saveAndFlush(new Holiday(sheetId, date));
        Set<LocalDate> on = holidays.findBySheetIdOrderByDateAsc(sheetId).stream().map(Holiday::getDate)
                .collect(Collectors.toSet());
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            // a due-by a steward set directly stays as set
            if (c.getStatus() == ClaimStatus.SETTLED || c.getStatus() == ClaimStatus.VOID || c.isDueBySet()) {
                continue;
            }
            LocalDate dueBy = late.dueBy(c);
            if (dueBy.isBefore(date)) {
                continue;
            }
            int terms = c.getDueTerms() != null ? c.getDueTerms() : late.settings().termsOn(c.getDate());
            LocalDate refixed = BusinessDays.after(c.getDate(), terms, on);
            if (!refixed.equals(c.getDueBy())) {
                c.setDueBy(refixed);
                c.setDueTerms(terms);
                claims.save(c);
            }
        }
        claims.flush();
        audit.change("HOLIDAY_ADDED", sheetId, by, "date", date);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * The terms-th business day after a date: counting forward from the day after it, skipping every
     * Saturday, Sunday and holiday on the sheet now (terms of 0: the date itself).
     */
    @Transactional(readOnly = true)
    public LocalDate businessDaysAfter(String sheetId, LocalDate date, int terms) {
        Set<LocalDate> on = holidays.findBySheetIdOrderByDateAsc(sheetId).stream().map(Holiday::getDate)
                .collect(Collectors.toSet());
        return BusinessDays.after(date, terms, on);
    }
}
