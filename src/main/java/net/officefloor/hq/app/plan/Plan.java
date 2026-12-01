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

/** A person's plan: a DRAFT claim of its amount on its start date, then every N days, up to its end date;
 *  or, monthly, on a day of the month (the month's last day when it is shorter) from its start. */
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

    @Column(name = "amount", nullable = false, precision = 17, scale = 2)
    private BigDecimal amount;

    @Column(name = "start_date", nullable = false)
    private LocalDate start;

    @Column(name = "every_days")
    private Integer every;

    @Column(name = "day_of_month")
    private Integer day;

    @Column(name = "end_date", nullable = false)
    private LocalDate end;

    /** The descendant sheet its claims are generated on (for the person of the same name), or null. */
    @Column(name = "target_sheet_id")
    private String targetSheetId;

    protected Plan() {
    }

    public Plan(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer every,
            Integer day, LocalDate end) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.start = start;
        this.every = every;
        this.day = day;
        this.end = end;
    }

    public Plan(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer every,
            Integer day, LocalDate end, String targetSheetId) {
        this(sheetId, personId, amount, start, every, day, end);
        this.targetSheetId = targetSheetId;
    }

    /** The plan's amount from now on: claims generated from then on take it. */
    public void changeAmount(BigDecimal amount) {
        this.amount = amount;
    }

    /** The plan now belongs to another person (the one its person was merged into). */
    public void moveTo(Long personId) {
        this.personId = personId;
    }

    /** The plan's dates up to its end and `upTo` (both included), earliest first. */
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

    /** Up to `count` of the plan's dates after `today` and on or before its end, earliest first. */
    public List<LocalDate> nextDates(LocalDate today, int count) {
        return nextDates(today, count, d -> false);
    }

    /** Up to `count` of the plan's dates after `today` and on or before its end that are not `skipped`,
     *  earliest first. */
    public List<LocalDate> nextDates(LocalDate today, int count, Predicate<LocalDate> skipped) {
        List<LocalDate> next = new ArrayList<>();
        if (day != null) {
            for (YearMonth m = YearMonth.from(start); next.size() < count && !m.atDay(1).isAfter(end);
                    m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(day, m.lengthOfMonth()));
                if (!d.isBefore(start) && !d.isAfter(end) && d.isAfter(today) && !skipped.test(d)) {
                    next.add(d);
                }
            }
            return next;
        }
        LocalDate d = start;
        if (d.isBefore(today)) {
            long steps = (today.toEpochDay() - start.toEpochDay()) / every;
            d = start.plusDays(steps * every);
        }
        for (; next.size() < count && !d.isAfter(end); d = d.plusDays(every)) {
            if (d.isAfter(today) && !skipped.test(d)) {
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

    public LocalDate getStart() {
        return start;
    }

    /** The interval in days, or null for a monthly plan. */
    public Integer getEvery() {
        return every;
    }

    /** The day of the month of a monthly plan, or null. */
    public Integer getDay() {
        return day;
    }

    public LocalDate getEnd() {
        return end;
    }

    /** The descendant sheet its claims are generated on, or null for the plan's own sheet. */
    public String getTargetSheetId() {
        return targetSheetId;
    }
}
