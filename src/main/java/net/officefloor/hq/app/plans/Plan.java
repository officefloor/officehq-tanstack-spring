package net.officefloor.hq.app.plans;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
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
 * A person's plan: an amount, made as a claim from its start up to its end either every N days or
 * monthly on a day of the month (exactly one of the two is set).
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

    @Column(name = "start_on", nullable = false)
    private LocalDate start;

    @Column(name = "every_days")
    private Integer every;

    @Column(name = "month_day")
    private Integer day;

    @Column(name = "end_on", nullable = false)
    private LocalDate end;

    /** The descendant sheet the plan makes its claims on; null for the plan's own sheet. */
    @Column(name = "target_sheet_id")
    private String targetSheetId;

    /** The plan's pauses, oldest first; the last is open while the plan is paused. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "plan_pause", joinColumns = @JoinColumn(name = "plan_id"))
    @OrderBy("pausedOn")
    private List<PlanPause> pauses = new ArrayList<>();

    /** The changes of the plan's amount, oldest first. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "plan_change", joinColumns = @JoinColumn(name = "plan_id"))
    @OrderBy("changedOn")
    private List<PlanChange> changes = new ArrayList<>();

    protected Plan() {
    }

    /** A plan every N days ({@code every} set) or monthly on a day of the month ({@code day} set). */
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

    /**
     * The plan dates up to and including {@code upTo} and the end: the start, then every N days; or,
     * for a monthly plan, its day in every month from the start's month (on the month's last day
     * when the month is shorter), leaving out any before the start.
     */
    public List<LocalDate> datesUpTo(LocalDate upTo) {
        List<LocalDate> dates = new ArrayList<>();
        if (day != null) {
            for (YearMonth m = YearMonth.from(start); ; m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(day, m.lengthOfMonth()));
                if (d.isAfter(end) || d.isAfter(upTo)) {
                    break;
                }
                if (!d.isBefore(start) && !skipped(d)) {
                    dates.add(d);
                }
            }
            return dates;
        }
        for (LocalDate d = start; !d.isAfter(end) && !d.isAfter(upTo); d = d.plusDays(every)) {
            if (!skipped(d)) {
                dates.add(d);
            }
        }
        return dates;
    }

    /** The first {@code limit} plan dates after {@code after} and on or before the end. */
    public List<LocalDate> nextDates(LocalDate after, int limit) {
        List<LocalDate> dates = new ArrayList<>();
        if (day != null) {
            for (YearMonth m = YearMonth.from(start); dates.size() < limit; m = m.plusMonths(1)) {
                LocalDate d = m.atDay(Math.min(day, m.lengthOfMonth()));
                if (d.isAfter(end)) {
                    break;
                }
                if (!d.isBefore(start) && d.isAfter(after) && !skipped(d)) {
                    dates.add(d);
                }
            }
            return dates;
        }
        LocalDate d = start;
        if (d.isBefore(after)) {
            long steps = (java.time.temporal.ChronoUnit.DAYS.between(start, after) / every);
            d = start.plusDays(steps * every);
        }
        for (; !d.isAfter(end) && dates.size() < limit; d = d.plusDays(every)) {
            if (d.isAfter(after) && !skipped(d)) {
                dates.add(d);
            }
        }
        return dates;
    }

    /** Whether a plan date falls in one of the plan's pauses: skipped, not postponed. */
    private boolean skipped(LocalDate date) {
        return pauses.stream().anyMatch(p -> p.skips(date));
    }

    /** Whether the plan is paused now (paused and not yet resumed). */
    public boolean isPaused() {
        return !pauses.isEmpty() && pauses.get(pauses.size() - 1).isOpen();
    }

    /** Pauses the plan from {@code on}; the caller has checked it is running. */
    public void pause(LocalDate on) {
        pauses.add(new PlanPause(on));
    }

    /** Resumes the plan from {@code on}; the caller has checked it is paused. */
    public void resume(LocalDate on) {
        pauses.get(pauses.size() - 1).resume(on);
    }

    /** Changes the plan's amount from {@code on}: claims generated from now on are of the new amount. */
    public void changeAmount(LocalDate on, BigDecimal amount) {
        this.amount = amount;
        changes.add(new PlanChange(on, amount));
    }

    /** The changes of the plan's amount, oldest first. */
    public List<PlanChange> getChanges() {
        return List.copyOf(changes);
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

    /** Moves the plan with its person, transferred to another sheet as {@code personId}. */
    public void transferTo(String sheetId, Long personId) {
        this.sheetId = sheetId;
        this.personId = personId;
    }

    /** Moves the plan to the person its person is merged into. */
    public void mergeInto(Long personId) {
        this.personId = personId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getStart() {
        return start;
    }

    /** Every N days, or null for a monthly plan. */
    public Integer getEvery() {
        return every;
    }

    /** The day of the month of a monthly plan, or null for a plan every N days. */
    public Integer getDay() {
        return day;
    }

    public LocalDate getEnd() {
        return end;
    }

    /** The descendant sheet the plan makes its claims on; null for the plan's own sheet. */
    public String getTargetSheetId() {
        return targetSheetId;
    }

    public void setTargetSheetId(String targetSheetId) {
        this.targetSheetId = targetSheetId;
    }
}
