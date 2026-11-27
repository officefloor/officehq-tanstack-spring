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

/**
 * A person's plan: an amount, from a start date up to an end date, either every N days or monthly on a
 * day of the month (exactly one of the two is set).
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

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "start_date", nullable = false, updatable = false)
    private LocalDate start;

    @Column(name = "every_days", updatable = false)
    private Integer every;

    @Column(name = "day_of_month", updatable = false)
    private Integer day;

    @Column(name = "end_date", nullable = false, updatable = false)
    private LocalDate end;

    /** The descendant sheet the plan's claims are made on, or null for the plan's own sheet. */
    @Column(name = "target_sheet", updatable = false)
    private String targetSheet;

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
            LocalDate end, String targetSheet) {
        this(sheetId, personId, amount, start, every, day, end);
        this.targetSheet = targetSheet;
    }

    /** The descendant sheet the plan's claims are made on, or null for the plan's own sheet. */
    public String getTargetSheet() {
        return targetSheet;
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

    /** Change the amount the plan's claims are made with from now on. */
    public void changeAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public LocalDate getStart() {
        return start;
    }

    /** Every N days, or null for a monthly plan. */
    public Integer getEvery() {
        return every;
    }

    /** The day of the month a monthly plan runs on, or null for an every-N-days plan. */
    public Integer getDay() {
        return day;
    }

    public LocalDate getEnd() {
        return end;
    }

    /**
     * The plan's dates up to its end and {@code upTo}, in order: the start then every N days, or for a
     * monthly plan its day in every month from the start's month (a day beyond the month's length
     * falling on its last day), leaving out dates before the start.
     */
    public List<LocalDate> datesUpTo(LocalDate upTo) {
        List<LocalDate> out = new ArrayList<>();
        LocalDate last = upTo.isBefore(end) ? upTo : end;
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

    /**
     * The first {@code limit} plan dates after {@code after} and on or before the plan's end, in order.
     */
    public List<LocalDate> datesAfter(LocalDate after, int limit) {
        List<LocalDate> out = new ArrayList<>();
        if (day != null) {
            for (YearMonth m = YearMonth.from(start); out.size() < limit && !m.atDay(1).isAfter(end);
                    m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(day, m.lengthOfMonth()));
                if (!d.isBefore(start) && d.isAfter(after) && !d.isAfter(end)) {
                    out.add(d);
                }
            }
            return out;
        }
        LocalDate d = start;
        if (d.isBefore(after) || d.isEqual(after)) {
            long steps = java.time.temporal.ChronoUnit.DAYS.between(start, after) / every + 1;
            d = start.plusDays(steps * every);
        }
        for (; out.size() < limit && !d.isAfter(end); d = d.plusDays(every)) {
            out.add(d);
        }
        return out;
    }

    /** The plan's dates up to its end and {@code upTo} that no pause skips, in order. */
    public List<LocalDate> datesUpTo(LocalDate upTo, List<PlanPause> pauses) {
        return datesUpTo(upTo).stream().filter(d -> !skipped(d, pauses)).toList();
    }

    /**
     * The first {@code limit} plan dates after {@code after}, on or before the end, that no pause skips;
     * none while the plan is paused (not resumed).
     */
    public List<LocalDate> datesAfter(LocalDate after, int limit, List<PlanPause> pauses) {
        if (pauses.stream().anyMatch(PlanPause::isOpen)) {
            return List.of();
        }
        if (pauses.isEmpty()) {
            return datesAfter(after, limit);
        }
        return datesUpTo(end).stream().filter(d -> d.isAfter(after) && !skipped(d, pauses)).limit(limit).toList();
    }

    private static boolean skipped(LocalDate date, List<PlanPause> pauses) {
        return pauses.stream().anyMatch(p -> p.covers(date));
    }
}
