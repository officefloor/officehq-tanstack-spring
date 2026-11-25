package net.officefloor.hq.app.plan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A person's plan: a claim of the amount is due on the start date, then every {@code every} days,
 *  up to the end date; or, for a monthly plan, on day {@code day} of every month from the start's
 *  month (a day beyond the month's length falling on its last day, dates before the start left out). */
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

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(name = "start_date", nullable = false)
    private LocalDate start;

    @Column(name = "every_days")
    private Integer every;

    @Column(name = "day_of_month")
    private Integer day;

    @Column(name = "end_date", nullable = false)
    private LocalDate end;

    /** The descendant sheet the plan's claims are generated on; null for the plan's own sheet. */
    @Column(name = "target_sheet_id")
    private String targetSheet;

    protected Plan() {}

    public Plan(String sheetId, long personId, BigDecimal amount, LocalDate start, Integer every, Integer day,
            LocalDate end) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.start = start;
        this.every = every;
        this.day = day;
        this.end = end;
    }

    public Long getId() { return id; }

    /** The descendant sheet the plan's claims are generated on; null for the plan's own sheet. */
    public String getTargetSheet() { return targetSheet; }

    public void setTargetSheet(String targetSheet) { this.targetSheet = targetSheet; }

    public String getSheetId() { return sheetId; }

    public long getPersonId() { return personId; }

    public BigDecimal getAmount() { return amount; }

    /** Changes the amount the plan's claims are made with from now on. */
    public void changeAmount(BigDecimal amount) { this.amount = amount; }

    public LocalDate getStart() { return start; }

    /** Every N days; null for a monthly plan. */
    public Integer getEvery() { return every; }

    /** The day of the month (1 to 31) of a monthly plan; null for an every-N-days plan. */
    public Integer getDay() { return day; }

    /** The plan dates from the start up to and including {@code last}, in order. */
    public java.util.List<LocalDate> dates(LocalDate last) {
        java.util.List<LocalDate> out = new java.util.ArrayList<>();
        if (day != null) {
            for (java.time.YearMonth m = java.time.YearMonth.from(start); !m.atDay(1).isAfter(last); m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(day, m.lengthOfMonth()));
                if (!d.isBefore(start) && !d.isAfter(last)) {
                    out.add(d);
                }
            }
        } else {
            for (LocalDate d = start; !d.isAfter(last); d = d.plusDays(every)) {
                out.add(d);
            }
        }
        return out;
    }

    /** Up to {@code count} plan dates after {@code today} and on or before the end, in order. */
    public java.util.List<LocalDate> nextDates(LocalDate today, int count) {
        return nextDates(today, count, d -> false);
    }

    /** Up to {@code count} plan dates after {@code today} and on or before the end, leaving out those
     *  {@code skipped}, in order. */
    public java.util.List<LocalDate> nextDates(LocalDate today, int count,
            java.util.function.Predicate<LocalDate> skipped) {
        java.util.List<LocalDate> out = new java.util.ArrayList<>();
        if (day != null) {
            java.time.YearMonth m = java.time.YearMonth.from(today.isAfter(start) ? today : start);
            for (; out.size() < count && !m.atDay(1).isAfter(end); m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(day, m.lengthOfMonth()));
                if (!d.isBefore(start) && d.isAfter(today) && !d.isAfter(end) && !skipped.test(d)) {
                    out.add(d);
                }
            }
        } else {
            // The first plan date after today: skip the whole intervals up to today.
            LocalDate d = start;
            if (!d.isAfter(today)) {
                long steps = java.time.temporal.ChronoUnit.DAYS.between(start, today) / every + 1;
                d = start.plusDays(steps * every);
            }
            for (; out.size() < count && !d.isAfter(end); d = d.plusDays(every)) {
                if (!skipped.test(d)) {
                    out.add(d);
                }
            }
        }
        return out;
    }

    public LocalDate getEnd() { return end; }
}
