package net.officefloor.hq.app.holiday;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final ClaimRepository claims;
    private final RollupService rollup;

    public HolidayService(HolidayRepository holidays, SheetService sheets, EntityManager entityManager,
            ApplicationEventPublisher events, ClaimRepository claims, RollupService rollup) {
        this.claims = claims;
        this.rollup = rollup;
        this.holidays = holidays;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    /** The sheet's holidays, by date. */
    @Transactional(readOnly = true)
    public List<Holiday> list(String sheetId) {
        sheets.get(sheetId);
        return holidays.findBySheetIdOrderByDateAsc(sheetId);
    }

    /**
     * Add a holiday to the sheet; a date already on its list is refused. Every claim that is not SETTLED
     * or VOID and is due by the holiday or later has its due-by worked out again from its date, with the
     * terms it was fixed with, over the sheet's holidays now (a due-by a steward set directly stays as set); any figures that moves follow as rollup lines.
     */
    @Transactional
    public Holiday add(String sheetId, LocalDate date, String user) {
        // Lock the sheet so the same date added twice at once cannot both pass the check.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (holidays.existsBySheetIdAndDate(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That date is already a holiday");
        }
        return rollup.tracking(sheetId, user, () -> {
            Set<LocalDate> before = holidayDates(sheetId);
            Holiday saved = holidays.saveAndFlush(new Holiday(sheetId, date));
            events.publishEvent(new AuditEvent("HOLIDAY_ADDED", sheetId, user.strip(), "date=" + saved.getDate()));
            Set<LocalDate> now = new java.util.HashSet<>(before);
            now.add(saved.getDate());
            for (Claim c : claims.findBySheetIdOrderByIdDesc(sheetId)) {
                if (c.getStatus() == ClaimStatus.SETTLED || c.getStatus() == ClaimStatus.VOID
                        || c.getStatus() == ClaimStatus.DELETED
                        || c.isDueBySet()
                        || c.getDueBy() == null || c.getDueBy().isBefore(saved.getDate())) {
                    continue;
                }
                int terms = c.getTerms() != null ? c.getTerms()
                        : businessDaysBetween(before, c.getDate(), c.getDueBy());
                c.setTerms(terms);
                c.setDueBy(businessDaysAfter(now, c.getDate(), terms));
            }
            claims.flush();
            return saved;
        });
    }

    private Set<LocalDate> holidayDates(String sheetId) {
        return holidays.findBySheetIdOrderByDateAsc(sheetId).stream().map(Holiday::getDate)
                .collect(Collectors.toSet());
    }

    /**
     * The terms-th business day after the date: counting forward from the day after it, skipping every
     * Saturday, Sunday and holiday on the sheet. Terms of zero leave the date itself.
     */
    @Transactional(readOnly = true)
    public LocalDate businessDaysAfter(String sheetId, LocalDate date, int terms) {
        return businessDaysAfter(holidayDates(sheetId), date, terms);
    }

    /** The terms-th day after the date that is neither a Saturday, a Sunday nor one of the holidays. */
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

    /** How many business days there are after the date up to and including the later day (none when not later). */
    public static int businessDaysBetween(Set<LocalDate> holidays, LocalDate date, LocalDate later) {
        int n = 0;
        for (LocalDate d = date.plusDays(1); !d.isAfter(later); d = d.plusDays(1)) {
            if (isBusinessDay(holidays, d)) {
                n++;
            }
        }
        return n;
    }

    /** Whether the day is neither a Saturday, a Sunday nor one of the holidays. */
    public static boolean isBusinessDay(Set<LocalDate> holidays, LocalDate day) {
        DayOfWeek dow = day.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !holidays.contains(day);
    }
}
