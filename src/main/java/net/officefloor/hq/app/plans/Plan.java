package net.officefloor.hq.app.plans;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/** A person's plan: an amount, a start date, either every N days (N at least 1) or monthly on a day of the month (1 to
 *  31), and an end date not before the start. */
@Entity
@Table(name = "plan")
public class Plan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private long personId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "every_days")
    private Integer everyDays;

    @Column(name = "day_of_month")
    private Integer dayOfMonth;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    /** A descendant sheet whose same-named person the claims are generated for; null: this sheet. */
    @Column(name = "target_sheet_id")
    private String targetSheetId;

    protected Plan() {}

    public Plan(String sheetId, long personId, BigDecimal amount, LocalDate startDate, Integer everyDays,
                Integer dayOfMonth, LocalDate endDate) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.startDate = startDate;
        this.everyDays = everyDays;
        this.dayOfMonth = dayOfMonth;
        this.endDate = endDate;
    }

    public Plan(String sheetId, long personId, BigDecimal amount, LocalDate startDate, Integer everyDays,
                Integer dayOfMonth, LocalDate endDate, String targetSheetId) {
        this(sheetId, personId, amount, startDate, everyDays, dayOfMonth, endDate);
        this.targetSheetId = targetSheetId;
    }

    /** The plan's dates up to its end and {@code upTo}: the start, then every N days; or, for a monthly plan, its day
     *  in every month from the start's month (a day beyond the month's length on its last day), those before the
     *  start left out. */
    public List<LocalDate> datesUpTo(LocalDate upTo) {
        LocalDate last = endDate.isBefore(upTo) ? endDate : upTo;
        List<LocalDate> out = new ArrayList<>();
        if (dayOfMonth != null) {
            for (YearMonth m = YearMonth.from(startDate); !m.atDay(1).isAfter(last); m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(dayOfMonth, m.lengthOfMonth()));
                if (!d.isBefore(startDate) && !d.isAfter(last)) out.add(d);
            }
            return out;
        }
        for (LocalDate d = startDate; !d.isAfter(last); d = d.plusDays(everyDays)) out.add(d);
        return out;
    }

    /** The first {@code count} plan dates after {@code after} and on or before the end, in date order. */
    public List<LocalDate> datesAfter(LocalDate after, int count) {
        List<LocalDate> out = new ArrayList<>();
        if (dayOfMonth != null) {
            YearMonth m = YearMonth.from(after.isBefore(startDate) ? startDate : after);
            for (; out.size() < count && !m.atDay(1).isAfter(endDate); m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(dayOfMonth, m.lengthOfMonth()));
                if (!d.isBefore(startDate) && d.isAfter(after) && !d.isAfter(endDate)) out.add(d);
            }
            return out;
        }
        LocalDate d = startDate;
        if (!d.isAfter(after)) {
            long steps = java.time.temporal.ChronoUnit.DAYS.between(startDate, after) / everyDays + 1;
            d = startDate.plusDays(steps * everyDays);
        }
        for (; out.size() < count && !d.isAfter(endDate); d = d.plusDays(everyDays)) out.add(d);
        return out;
    }

    /** The first {@code count} plan dates after {@code after} and on or before the end that {@code skipped} does not
     *  leave out, in date order; none on or after {@code stopFrom} (null: no such day), the day an open pause began. */
    public List<LocalDate> datesAfter(LocalDate after, int count, java.util.function.Predicate<LocalDate> skipped,
                                      LocalDate stopFrom) {
        List<LocalDate> out = new ArrayList<>();
        LocalDate cursor = after;
        while (out.size() < count) {
            List<LocalDate> batch = datesAfter(cursor, Math.max(count, 16));
            if (batch.isEmpty()) break;
            for (LocalDate d : batch) {
                if (stopFrom != null && !d.isBefore(stopFrom)) return out;
                if (!skipped.test(d) && out.size() < count) out.add(d);
            }
            cursor = batch.get(batch.size() - 1);
        }
        return out;
    }

    /** Change the amount the plan's claims are generated with from now on. */
    public void changeAmount(BigDecimal amount) { this.amount = amount; }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public long getPersonId() { return personId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getStartDate() { return startDate; }
    /** Every N days; null for a monthly plan. */
    public Integer getEveryDays() { return everyDays; }
    /** The day of the month of a monthly plan; null otherwise. */
    public Integer getDayOfMonth() { return dayOfMonth; }
    public LocalDate getEndDate() { return endDate; }
    /** The descendant sheet the plan's claims are generated on; null: the plan's own sheet. */
    public String getTargetSheetId() { return targetSheetId; }
}
