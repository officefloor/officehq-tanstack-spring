package net.officefloor.hq.app.holidays;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final ClaimRepository claims;
    private final Rollup rollup;
    private final ApplicationEventPublisher events;

    public HolidayService(HolidayRepository holidays, SheetService sheets, ClaimRepository claims, Rollup rollup,
                          ApplicationEventPublisher events) {
        this.holidays = holidays;
        this.claims = claims;
        this.rollup = rollup;
        this.sheets = sheets;
        this.events = events;
    }

    /** The sheet's holidays, by date. */
    @Transactional(readOnly = true)
    public List<Holiday> list(String sheetId) {
        return holidays.findBySheetIdOrderByDateAsc(sheetId);
    }

    /** Add a holiday to the sheet; refused (409, nothing written) when the date is already one of its holidays. */
    @Transactional
    public Holiday add(String sheetId, String user, LocalDate date) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        if (holidays.existsBySheetIdAndDate(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that date is already a holiday");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Holiday saved = holidays.saveAndFlush(new Holiday(sheetId, date));
        redate(sheetId, date);
        events.publishEvent(HolidayChanged.added(user, saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Re-fix the due-by of every claim on the sheet that is not SETTLED or VOID and is due on or after the new
     *  holiday {@code added} (unless a steward set its due-by directly): worked out again from its date, with the terms it was fixed with, over the sheet's
     *  holidays now. */
    private void redate(String sheetId, LocalDate added) {
        Set<LocalDate> days = holidays.findBySheetIdOrderByDateAsc(sheetId).stream().map(Holiday::getDate)
                .collect(Collectors.toSet());
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            if (c.getStatus() == ClaimStatus.SETTLED || c.getStatus() == ClaimStatus.VOID) continue;
            if (c.getDueBy().isBefore(added)) continue;
            // a due-by a steward set directly stays as set
            if (c.isDueBySet()) continue;
            LocalDate dueBy = businessDaysAfter(c.getDate(), c.getTerms(), days);
            if (!dueBy.equals(c.getDueBy())) {
                c.fixDueBy(dueBy, c.getTerms());
                claims.save(c);
            }
        }
        claims.flush();
    }

    /** A due-by counted in business days: the {@code terms}-th day after {@code date} (counting forward from the day
     *  after it) that is not a Saturday, a Sunday or one of the sheet's holidays as they are now. Terms of 0 leave the
     *  date itself. Fixed when a claim is created; worked out again when a holiday is added on or before it. */
    @Transactional(propagation = Propagation.MANDATORY)
    public LocalDate businessDaysAfter(String sheetId, LocalDate date, int terms) {
        Set<LocalDate> days = holidays.findBySheetIdOrderByDateAsc(sheetId).stream().map(Holiday::getDate)
                .collect(Collectors.toSet());
        return businessDaysAfter(date, terms, days);
    }

    /** The {@code terms}-th business day after {@code date}, skipping weekends and the given holidays. */
    public static LocalDate businessDaysAfter(LocalDate date, int terms, Set<LocalDate> holidays) {
        LocalDate d = date;
        for (int left = terms; left > 0; ) {
            d = d.plusDays(1);
            if (isBusinessDay(d, holidays)) left--;
        }
        return d;
    }

    /** Whether a day is a business day: not a Saturday, a Sunday or one of the holidays. */
    public static boolean isBusinessDay(LocalDate d, Set<LocalDate> holidays) {
        java.time.DayOfWeek w = d.getDayOfWeek();
        return w != java.time.DayOfWeek.SATURDAY && w != java.time.DayOfWeek.SUNDAY && !holidays.contains(d);
    }
}
