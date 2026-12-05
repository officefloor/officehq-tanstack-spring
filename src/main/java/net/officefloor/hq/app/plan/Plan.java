package net.officefloor.hq.app.plan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * A person's plan: a claim of the amount on the start date, then every N days, up to the end date;
 * or, for a monthly plan, on a day of the month (1 to 31) in every month from the start's month (a
 * day beyond the month's length falling on its last day), dates before the start left out.
 */
@Entity
@Table(name = "plan")
public class Plan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "start_date", nullable = false)
    private LocalDate start;

    @Column(name = "every_days")
    private Integer every;

    @Column(name = "day_of_month")
    private Integer day;

    @Column(name = "end_date", nullable = false)
    private LocalDate end;

    /** A descendant sheet the plan's claims are generated on, or null for the plan's own sheet. */
    @Column(name = "target_sheet_id")
    private String targetSheetId;

    protected Plan() {
    }

    public Plan(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer every, Integer day,
            LocalDate end) {
        this(sheetId, personId, amount, start, every, day, end, null);
    }

    public Plan(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer every, Integer day,
            LocalDate end, String targetSheetId) {
        this.targetSheetId = targetSheetId;
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.start = start;
        this.every = every;
        this.day = day;
        this.end = end;
    }

    /**
     * The plan's dates on or before {@code upTo} and the end: the start, then every N days; or, for a
     * monthly plan, its day in every month from the start's month, not before the start.
     */
    public List<LocalDate> datesUpTo(LocalDate upTo) {
        LocalDate last = end.isBefore(upTo) ? end : upTo;
        List<LocalDate> dates = new ArrayList<>();
        if (day != null) {
            for (YearMonth m = YearMonth.from(start); !m.atDay(1).isAfter(last); m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(day, m.lengthOfMonth()));
                if (!d.isBefore(start) && !d.isAfter(last)) {
                    dates.add(d);
                }
            }
            return dates;
        }
        for (LocalDate d = start; !d.isAfter(last); d = d.plusDays(every)) {
            dates.add(d);
        }
        return dates;
    }

    /**
     * The first {@code count} plan dates after {@code today} and on or before the end, in order.
     */
    public List<LocalDate> nextDates(LocalDate today, int count) {
        return nextDates(today, count, d -> false);
    }

    /**
     * The first {@code count} plan dates after {@code today} and on or before the end that are not
     * {@code skipped}, in order.
     */
    public List<LocalDate> nextDates(LocalDate today, int count, Predicate<LocalDate> skipped) {
        List<LocalDate> next = new ArrayList<>();
        if (day != null) {
            for (YearMonth m = YearMonth.from(start); next.size() < count && !m.atDay(1).isAfter(end);
                    m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(day, m.lengthOfMonth()));
                if (!d.isBefore(start) && d.isAfter(today) && !d.isAfter(end) && !skipped.test(d)) {
                    next.add(d);
                }
            }
            return next;
        }
        LocalDate d = start;
        if (!today.isBefore(start)) {
            long steps = ChronoUnit.DAYS.between(start, today) / every + 1;
            d = start.plusDays(steps * every);
        }
        for (; next.size() < count && !d.isAfter(end); d = d.plusDays(every)) {
            if (!skipped.test(d)) {
                next.add(d);
            }
        }
        return next;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getPersonId() {
        return personId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    /** Change the amount of the claims generated from now on; those already generated keep theirs. */
    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public LocalDate getStart() {
        return start;
    }

    /** Every N days, or null for a monthly plan. */
    public Integer getEvery() {
        return every;
    }

    /** The day of the month of a monthly plan, or null for one that runs every N days. */
    public Integer getDay() {
        return day;
    }

    public LocalDate getEnd() {
        return end;
    }

    /** The descendant sheet the plan's claims are generated on, or null for the plan's own sheet. */
    public String getTargetSheetId() {
        return targetSheetId;
    }
}
