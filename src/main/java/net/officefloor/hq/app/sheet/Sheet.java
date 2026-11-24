package net.officefloor.hq.app.sheet;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** A sheet: the unit everything else in the app is kept under, identified by a typed id. */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's own "today": every date decision and default date on this sheet uses it. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given out on this sheet (0 before the first claim is opened). */
    @Column(name = "last_claim_number", nullable = false, insertable = false, updatable = false)
    private long lastClaimNumber;

    /** The highest due a clerk may settle (two decimals); null when there is no limit. */
    @Column(name = "clerk_limit", precision = 14, scale = 2)
    private BigDecimal clerkLimit;

    /** The floor: a claim's live due is at least this (two decimals); starts at 1.00. */
    @Column(name = "due_floor", nullable = false, precision = 14, scale = 2)
    private BigDecimal floor = DEFAULT_FLOOR;

    public static final BigDecimal DEFAULT_FLOOR = new BigDecimal("1.00");

    /** The cap: a person's due-total is at most this (two decimals); null when there is no cap. */
    @Column(name = "due_cap", precision = 14, scale = 2)
    private BigDecimal cap;

    /** The terms: a claim's due-by is its date plus this many days; starts at 14. */
    @Column(name = "terms_days", nullable = false)
    private int terms = DEFAULT_TERMS;

    public static final int DEFAULT_TERMS = 14;

    /** The terms set per grade; a grade without its own terms uses the sheet's terms. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "sheet_grade_terms", joinColumns = @JoinColumn(name = "sheet_id"))
    @MapKeyColumn(name = "grade")
    @Column(name = "terms_days", nullable = false)
    private java.util.Map<String, Integer> gradeTerms = new java.util.TreeMap<>();

    /** The late percent (two decimals): an overdue claim's due gains this percent of its figure for
     *  every full 30 days it is overdue; starts at 0.00. */
    @Column(name = "late_pct", nullable = false, precision = 7, scale = 2)
    private BigDecimal latePct = DEFAULT_LATE_PCT;

    public static final BigDecimal DEFAULT_LATE_PCT = new BigDecimal("0.00");

    /** The rounding policy date: a claim dated before it rounds half up, one dated on or after it
     *  half to even; null: the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** Period numbering from: while the sheet's today is on or after it, a claim opened is numbered
     *  within its period; null: off. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** How many days make one late period. */
    public static final int LATE_PERIOD_DAYS = 30;

    protected Sheet() {}

    public Sheet(String id, String createdBy, Instant createdAt, LocalDate today) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.today = today;
    }

    public String getId() { return id; }

    public String getCreatedBy() { return createdBy; }

    public Instant getCreatedAt() { return createdAt; }

    public LocalDate getToday() { return today; }

    public void setToday(LocalDate today) { this.today = today; }

    public BigDecimal getClerkLimit() { return clerkLimit; }

    public void setClerkLimit(BigDecimal clerkLimit) { this.clerkLimit = clerkLimit; }

    public BigDecimal getFloor() { return floor; }

    public void setFloor(BigDecimal floor) { this.floor = floor; }

    public BigDecimal getCap() { return cap; }

    public void setCap(BigDecimal cap) { this.cap = cap; }

    /** A person's due-total as it counts: at most the cap (null stays null: n/a is not capped). */
    public BigDecimal capped(BigDecimal dueTotal) {
        return dueTotal == null || cap == null || dueTotal.compareTo(cap) <= 0 ? dueTotal : cap.setScale(2);
    }

    public int getTerms() { return terms; }

    public void setTerms(int terms) { this.terms = terms; }

    /** The terms set per grade, by grade (a grade not in it uses the sheet's terms). */
    public java.util.Map<String, Integer> getGradeTerms() { return java.util.Collections.unmodifiableMap(gradeTerms); }

    public void setGradeTerms(String grade, int terms) { gradeTerms.put(grade, terms); }

    /** The terms for a grade: its own when set, else the sheet's. */
    public int termsFor(String grade) {
        Integer own = grade == null ? null : gradeTerms.get(grade);
        return own != null ? own : terms;
    }

    public BigDecimal getLatePct() { return latePct; }

    public void setLatePct(BigDecimal latePct) { this.latePct = latePct; }

    public LocalDate getPolicyDate() { return policyDate; }

    public void setPolicyDate(LocalDate policyDate) { this.policyDate = policyDate; }

    public LocalDate getPeriodNumberingFrom() { return periodNumberingFrom; }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) { this.periodNumberingFrom = periodNumberingFrom; }

    /** How a claim whose rounding date (its own date, or for a correction the date of the claim it
     *  corrects) is {@code date} rounds: half up before the policy date (blank: the sheet's today),
     *  half to even on or after it. */
    public java.math.RoundingMode roundingFor(LocalDate date) {
        LocalDate policy = policyDate != null ? policyDate : today;
        return date.isBefore(policy) ? java.math.RoundingMode.HALF_UP : java.math.RoundingMode.HALF_EVEN;
    }

    /** Whether a claim whose due-by is {@code dueBy} is overdue on this sheet's today, given it is
     *  OPEN: its due-by is before today. */
    public boolean isOverdue(LocalDate dueBy) {
        return dueBy.isBefore(today);
    }

    /** The late charge on an OPEN claim due by {@code dueBy} whose figure is {@code figure}: the late
     *  percent of the figure for every full 30 days past its due-by up to today, rounded like a due
     *  (by {@code rounding}, two decimals). Zero when not overdue a full period; null when the figure is n/a. */
    public BigDecimal lateCharge(BigDecimal figure, LocalDate dueBy, java.math.RoundingMode rounding) {
        if (figure == null) {
            return null;
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(dueBy, today);
        long periods = days <= 0 ? 0 : days / LATE_PERIOD_DAYS;
        if (periods == 0 || latePct.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return figure.multiply(latePct).multiply(BigDecimal.valueOf(periods)).movePointLeft(2)
                .setScale(2, rounding);
    }

    /** A figure with the late charge on top when the claim is OPEN (null stays null: n/a). */
    public BigDecimal withLateCharge(BigDecimal figure, LocalDate dueBy, boolean open, java.math.RoundingMode rounding) {
        // A correction (a negative figure) takes no late charge.
        if (figure == null || !open || figure.signum() < 0) {
            return figure;
        }
        return figure.add(lateCharge(figure, dueBy, rounding)).setScale(2);
    }

    /** A claim's live due on an amount at a rate (percent): amount × rate ÷ 100, rounded by
     *  {@code rounding} (see {@link #roundingFor}) to two decimals, and at least the floor (not for a
     *  correction: a negative amount). */
    public static BigDecimal liveDue(BigDecimal amount, BigDecimal pct, BigDecimal floor, java.math.RoundingMode rounding) {
        BigDecimal due = amount.multiply(pct).movePointLeft(2).setScale(2, rounding);
        // A correction (a negative amount) has no floor.
        return floor != null && amount.signum() >= 0 && due.compareTo(floor) < 0 ? floor.setScale(2) : due;
    }

    public long getLastClaimNumber() { return lastClaimNumber; }
}
