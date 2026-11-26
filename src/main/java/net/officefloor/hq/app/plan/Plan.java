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
 * A person's plan: {@code amount} on the start date, then every {@code everyDays} days, up to the end
 * date; or, monthly, on day {@code dayOfMonth} of every month from the start's month (a day beyond the
 * month's length falling on its last day), dates before the start left out, up to the end date.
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

    @Column(name = "every_days")
    private Integer everyDays;

    @Column(name = "day_of_month")
    private Integer dayOfMonth;

    @Column(name = "end_date", nullable = false)
    private LocalDate end;

    /** The descendant sheet whose same-named person gets the plan's claims, or null for the plan's own person. */
    @Column(name = "target_sheet_id")
    private String targetSheetId;

    protected Plan() {}

    public Plan(String sheetId, Long personId, BigDecimal amount, LocalDate start, Integer everyDays, Integer dayOfMonth,
                LocalDate end) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.start = start;
        this.everyDays = everyDays;
        this.dayOfMonth = dayOfMonth;
        this.end = end;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public Long getPersonId() { return personId; }

    public String getTargetSheetId() { return targetSheetId; }

    public void setTargetSheetId(String targetSheetId) { this.targetSheetId = targetSheetId; }

    public BigDecimal getAmount() { return amount; }

    /** Changes the amount of the claims generated from now on. */
    public void changeAmount(BigDecimal amount) { this.amount = amount; }

    public LocalDate getStart() { return start; }

    /** Every N days, or null for a monthly plan. */
    public Integer getEveryDays() { return everyDays; }

    /** The day of the month of a monthly plan, or null. */
    public Integer getDayOfMonth() { return dayOfMonth; }

    public LocalDate getEnd() { return end; }

    /** The plan's dates up to and including {@code upTo} (and never past its end), earliest first. */
    public List<LocalDate> datesUpTo(LocalDate upTo) {
        LocalDate last = end.isBefore(upTo) ? end : upTo;
        List<LocalDate> out = new ArrayList<>();
        if (dayOfMonth != null) {
            for (YearMonth m = YearMonth.from(start); !m.atDay(1).isAfter(last); m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(dayOfMonth, m.lengthOfMonth()));
                if (!d.isBefore(start) && !d.isAfter(last)) {
                    out.add(d);
                }
            }
            return out;
        }
        for (LocalDate d = start; !d.isAfter(last); d = d.plusDays(everyDays)) {
            out.add(d);
        }
        return out;
    }

    /**
     * Up to {@code limit} of the plan's dates after {@code after} and on or before its end that no pause
     * skips, earliest first.
     */
    public List<LocalDate> nextDatesAfter(LocalDate after, int limit, List<PlanPause> pauses) {
        List<LocalDate> out = new ArrayList<>();
        int want = limit;
        while (true) {
            List<LocalDate> some = nextDatesAfter(after, want);
            out.clear();
            for (LocalDate d : some) {
                if (pauses.stream().noneMatch(p -> p.skips(d))) {
                    out.add(d);
                    if (out.size() == limit) {
                        return out;
                    }
                }
            }
            if (some.size() < want) {
                return out;   // no more dates up to the end
            }
            want *= 2;
        }
    }

    /** Up to {@code limit} of the plan's dates after {@code after} and on or before its end, earliest first. */
    public List<LocalDate> nextDatesAfter(LocalDate after, int limit) {
        List<LocalDate> out = new ArrayList<>();
        if (dayOfMonth != null) {
            for (YearMonth m = YearMonth.from(start); out.size() < limit && !m.atDay(1).isAfter(end); m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(dayOfMonth, m.lengthOfMonth()));
                if (!d.isBefore(start) && d.isAfter(after) && !d.isAfter(end)) {
                    out.add(d);
                }
            }
            return out;
        }
        LocalDate d = start;
        if (d.isBefore(after) || d.isEqual(after)) {
            long steps = java.time.temporal.ChronoUnit.DAYS.between(start, after) / everyDays + 1;
            d = start.plusDays(steps * everyDays);
        }
        for (; out.size() < limit && !d.isAfter(end); d = d.plusDays(everyDays)) {
            out.add(d);
        }
        return out;
    }
}
