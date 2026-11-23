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

    /** One of the sheet's descendants the plan's claims are made on, for the person there of the
     *  same name; null: made on the plan's own sheet for its own person. */
    @Column(name = "target_sheet_id")
    private String targetSheetId;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    /** The day the plan was paused, while it is paused; null while it runs. */
    @Column(name = "paused_on")
    private LocalDate pausedOn;

    /** The plan's earlier, ended pauses: "from..to" (paused on, resumed on) separated by commas. */
    @Column(name = "pauses", length = 4000)
    private String pauses;

    /** The plan's amount changes, oldest first: "date=amount" separated by commas. */
    @Column(name = "amount_changes", length = 4000)
    private String amountChanges;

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
                if (!day.isBefore(start) && !day.isAfter(last) && !skipped(day)) {
                    dates.add(day);
                }
            }
        } else {
            for (LocalDate day = start; !day.isAfter(last); day = day.plusDays(everyDays)) {
                if (!skipped(day)) {
                    dates.add(day);
                }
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
                if (!day.isBefore(start) && day.isAfter(today) && !day.isAfter(end) && !skipped(day)) {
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
                if (day.isAfter(today) && !skipped(day)) {
                    next.add(day);
                }
            }
        }
        return next;
    }

    /** Change the plan's amount on {@code day}: claims generated from then on are of the new amount. */
    public void changeAmount(LocalDate day, BigDecimal newAmount) {
        this.amount = newAmount;
        String change = day + "=" + newAmount.toPlainString();
        this.amountChanges = amountChanges == null || amountChanges.isEmpty() ? change : amountChanges + "," + change;
    }

    /** The plan's amount changes, oldest first, each as "date amount=amount". */
    public java.util.List<String> amountChangeLines() {
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (amountChanges != null && !amountChanges.isEmpty()) {
            for (String change : amountChanges.split(",")) {
                int eq = change.indexOf('=');
                lines.add(change.substring(0, eq) + " amount=" + change.substring(eq + 1));
            }
        }
        return lines;
    }

    /** Whether the plan is paused now. */
    public boolean isPaused() {
        return pausedOn != null;
    }

    /** Pause the plan from {@code day}. */
    public void pause(LocalDate day) {
        this.pausedOn = day;
    }

    /** Resume the paused plan on {@code day}: its dates from the pause day up to the day before are skipped. */
    public void resume(LocalDate day) {
        String interval = pausedOn + ".." + day;
        this.pauses = pauses == null || pauses.isEmpty() ? interval : pauses + "," + interval;
        this.pausedOn = null;
    }

    /** Whether a plan date falls in a pause (on or after the day it was paused and before the day it
     *  was resumed, or any day on or after an unended pause's): such a date is skipped. */
    public boolean skipped(LocalDate day) {
        if (pausedOn != null && !day.isBefore(pausedOn)) {
            return true;
        }
        if (pauses != null && !pauses.isEmpty()) {
            for (String interval : pauses.split(",")) {
                int dots = interval.indexOf("..");
                LocalDate from = LocalDate.parse(interval.substring(0, dots));
                LocalDate to = LocalDate.parse(interval.substring(dots + 2));
                if (!day.isBefore(from) && day.isBefore(to)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The descendant sheet the plan's claims are made on, or null for the plan's own sheet. */
    public String getTargetSheetId() {
        return targetSheetId;
    }

    public void setTargetSheetId(String targetSheetId) {
        this.targetSheetId = targetSheetId;
    }

    public LocalDate getEnd() {
        return end;
    }

    public String getCreatedBy() {
        return createdBy;
    }
}
