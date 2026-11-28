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
 * A person's plan: an amount claimed on every plan date up to the end — from the start every N days,
 * or monthly on a day of the month (a day beyond the month's length falling on its last day).
 * Exactly one of everyDays and dayOfMonth is set.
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

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "every_days")
    private Integer everyDays;

    @Column(name = "day_of_month")
    private Integer dayOfMonth;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    /** A descendant sheet the plan's claims are made on, for the person of the same name; none: its own sheet. */
    @Column(name = "target_sheet_id")
    private String targetSheetId;

    protected Plan() {
    }

    public Plan(String sheetId, Long personId, BigDecimal amount, LocalDate startDate, Integer everyDays,
            Integer dayOfMonth, LocalDate endDate) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.startDate = startDate;
        this.everyDays = everyDays;
        this.dayOfMonth = dayOfMonth;
        this.endDate = endDate;
    }

    public Plan(String sheetId, Long personId, BigDecimal amount, LocalDate startDate, Integer everyDays,
            Integer dayOfMonth, LocalDate endDate, String targetSheetId) {
        this(sheetId, personId, amount, startDate, everyDays, dayOfMonth, endDate);
        this.targetSheetId = targetSheetId;
    }

    /** The descendant sheet the plan's claims are made on; none: its own sheet. */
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

    public LocalDate getStartDate() {
        return startDate;
    }

    /** Every N days, or null for a monthly plan. */
    public Integer getEveryDays() {
        return everyDays;
    }

    /** The day of the month a monthly plan runs on, or null for an every-N-days plan. */
    public Integer getDayOfMonth() {
        return dayOfMonth;
    }

    /** The plan dates from the start up to and including {@code last}, in order. */
    public List<LocalDate> datesUpTo(LocalDate last) {
        List<LocalDate> out = new ArrayList<>();
        if (dayOfMonth == null) {
            for (LocalDate on = startDate; !on.isAfter(last); on = on.plusDays(everyDays)) {
                out.add(on);
            }
            return out;
        }
        for (YearMonth m = YearMonth.from(startDate); !m.atDay(1).isAfter(last); m = m.plusMonths(1)) {
            LocalDate on = m.atDay(Math.min(dayOfMonth, m.lengthOfMonth()));
            if (!on.isBefore(startDate) && !on.isAfter(last)) {
                out.add(on);
            }
        }
        return out;
    }

    /** The first {@code count} plan dates after {@code after} and on or before the end, in order. */
    public List<LocalDate> datesAfter(LocalDate after, int count) {
        List<LocalDate> out = new ArrayList<>();
        if (dayOfMonth == null) {
            LocalDate on = startDate;
            if (on.isBefore(after) || on.isEqual(after)) {
                long steps = java.time.temporal.ChronoUnit.DAYS.between(startDate, after) / everyDays + 1;
                on = startDate.plusDays(steps * everyDays);
            }
            for (; out.size() < count && !on.isAfter(endDate); on = on.plusDays(everyDays)) {
                out.add(on);
            }
            return out;
        }
        YearMonth m = YearMonth.from(startDate.isAfter(after) ? startDate : after);
        for (; out.size() < count && !m.atDay(1).isAfter(endDate); m = m.plusMonths(1)) {
            LocalDate on = m.atDay(Math.min(dayOfMonth, m.lengthOfMonth()));
            if (!on.isBefore(startDate) && on.isAfter(after) && !on.isAfter(endDate)) {
                out.add(on);
            }
        }
        return out;
    }

    /** Change the amount claims generated from now on take. */
    public void changeAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public LocalDate getEndDate() {
        return endDate;
    }
}
