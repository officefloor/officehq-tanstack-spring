package net.officefloor.hq.app.plan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.history.HistoryListener;

/** A person's plan: a claim of {@code amount} on the start date and every {@code everyDays} days
 *  after it, or, for a monthly plan, on {@code dayOfMonth} of every month from the start's month
 *  (a day beyond the month's length on its last day, dates before the start left out), up to the
 *  end date. Exactly one of the two is set. A later id means the plan was added later. */
@Entity
@EntityListeners(HistoryListener.class)
@Table(name = "plan")
public class Plan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "start_date", nullable = false)
    private LocalDate start;

    @Column(name = "every_days")
    private Integer everyDays;

    @Column(name = "day_of_month")
    private Integer dayOfMonth;

    @Column(name = "end_date", nullable = false)
    private LocalDate end;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    protected Plan() {
    }

    public Plan(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer everyDays,
            Integer dayOfMonth, LocalDate end, String createdBy) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.start = start;
        this.everyDays = everyDays;
        this.dayOfMonth = dayOfMonth;
        this.end = end;
        this.createdBy = createdBy;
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

    public LocalDate getStart() {
        return start;
    }

    /** Every N days, or null for a monthly plan. */
    public Integer getEveryDays() {
        return everyDays;
    }

    /** The day of the month (1 to 31) of a monthly plan, or null for an every-N-days plan. */
    public Integer getDayOfMonth() {
        return dayOfMonth;
    }

    /** The plan's dates from the start up to and including {@code last}, in order. */
    public java.util.List<LocalDate> datesUpTo(LocalDate last) {
        java.util.List<LocalDate> dates = new java.util.ArrayList<>();
        if (dayOfMonth != null) {
            for (java.time.YearMonth month = java.time.YearMonth.from(start);
                    !month.atDay(1).isAfter(last); month = month.plusMonths(1)) {
                LocalDate day = month.atDay(Math.min(dayOfMonth, month.lengthOfMonth()));
                if (!day.isBefore(start) && !day.isAfter(last)) {
                    dates.add(day);
                }
            }
        } else {
            for (LocalDate day = start; !day.isAfter(last); day = day.plusDays(everyDays)) {
                dates.add(day);
            }
        }
        return dates;
    }

    /** Up to {@code count} of the plan's dates after {@code today} and on or before the end, in order. */
    public java.util.List<LocalDate> nextDates(LocalDate today, int count) {
        java.util.List<LocalDate> next = new java.util.ArrayList<>();
        if (today == null) {
            return next;
        }
        if (dayOfMonth != null) {
            java.time.YearMonth month = java.time.YearMonth.from(start);
            while (next.size() < count && !month.atDay(1).isAfter(end)) {
                LocalDate day = month.atDay(Math.min(dayOfMonth, month.lengthOfMonth()));
                if (!day.isBefore(start) && day.isAfter(today) && !day.isAfter(end)) {
                    next.add(day);
                }
                month = month.plusMonths(1);
            }
        } else {
            LocalDate day = start;
            if (today.isAfter(start)) {
                long steps = java.time.temporal.ChronoUnit.DAYS.between(start, today) / everyDays + 1;
                day = start.plusDays(steps * everyDays);
            }
            for (; next.size() < count && !day.isAfter(end); day = day.plusDays(everyDays)) {
                if (day.isAfter(today)) {
                    next.add(day);
                }
            }
        }
        return next;
    }

    public LocalDate getEnd() {
        return end;
    }

    public String getCreatedBy() {
        return createdBy;
    }
}
