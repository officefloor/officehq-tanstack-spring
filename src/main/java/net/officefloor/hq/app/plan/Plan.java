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
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * A person's plan: a DRAFT claim of the amount on every plan date up to the end. The plan dates are
 * either the start, then every N days; or (monthly) a day of the month in every month from the
 * start's month, a day beyond the month's length falling on its last day, dates before the start
 * left out.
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

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "start_date", nullable = false)
    private LocalDate start;

    /** Every N days; null for a monthly plan. */
    @Column(name = "every_days")
    private Integer every;

    /** The day of the month (1 to 31) of a monthly plan; null for an every-N-days plan. */
    @Column(name = "day_of_month")
    private Integer day;

    @Column(name = "end_date", nullable = false)
    private LocalDate end;

    /** The descendant sheet the plan's claims are made on, for the person of the same name there;
     *  null when they are made on the plan's own sheet. */
    @Column(name = "target_sheet_id")
    private String targetSheetId;

    protected Plan() {
    }

    public Plan(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer every, Integer day,
            LocalDate end) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.start = start;
        this.every = every;
        this.day = day;
        this.end = end;
    }

    public Plan(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer every, Integer day,
            LocalDate end, String targetSheetId) {
        this(sheetId, personId, amount, start, every, day, end);
        this.targetSheetId = targetSheetId;
    }

    public String getTargetSheetId() {
        return targetSheetId;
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

    /** Changes the amount of the claims generated from now on. */
    public void changeAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public LocalDate getStart() {
        return start;
    }

    public Integer getEvery() {
        return every;
    }

    public Integer getDay() {
        return day;
    }

    public LocalDate getEnd() {
        return end;
    }

    /** The plan dates up to and including {@code until} (and the end), earliest first. */
    public List<LocalDate> datesUpTo(LocalDate until) {
        LocalDate last = end.isBefore(until) ? end : until;
        List<LocalDate> out = new ArrayList<>();
        if (day != null) {
            for (YearMonth m = YearMonth.from(start); !m.atDay(1).isAfter(last); m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(day, m.lengthOfMonth()));
                if (!d.isBefore(start) && !d.isAfter(last)) {
                    out.add(d);
                }
            }
            return out;
        }
        for (LocalDate d = start; !d.isAfter(last); d = d.plusDays(every)) {
            out.add(d);
        }
        return out;
    }

    /** The first {@code count} plan dates after {@code after} and on or before the end, in order. */
    public List<LocalDate> datesAfter(LocalDate after, int count) {
        return datesAfter(after, count, d -> false);
    }

    /** The first {@code count} plan dates after {@code after} and on or before the end that are not
     *  {@code skipped}, in order. */
    public List<LocalDate> datesAfter(LocalDate after, int count, Predicate<LocalDate> skipped) {
        List<LocalDate> out = new ArrayList<>();
        if (day != null) {
            YearMonth m = YearMonth.from(start.isAfter(after) ? start : after);
            for (; out.size() < count && !m.atDay(1).isAfter(end); m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(day, m.lengthOfMonth()));
                if (!d.isBefore(start) && d.isAfter(after) && !d.isAfter(end) && !skipped.test(d)) {
                    out.add(d);
                }
            }
            return out;
        }
        LocalDate d = start;
        if (!d.isAfter(after)) {
            long steps = java.time.temporal.ChronoUnit.DAYS.between(start, after) / every + 1;
            d = start.plusDays(steps * every);
        }
        for (; out.size() < count && !d.isAfter(end); d = d.plusDays(every)) {
            if (!skipped.test(d)) {
                out.add(d);
            }
        }
        return out;
    }
}
