package net.officefloor.hq.app.sheet;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.TreeMap;

/** A sheet: the unit everything else in the app is kept under. */
@Entity
@Table(name = "sheet")
public class Sheet {

    /** The floor a sheet starts with. */
    public static final BigDecimal DEFAULT_FLOOR = new BigDecimal("1.00");

    /** The terms (days) a sheet starts with. */
    public static final int DEFAULT_TERMS = 14;

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's own today: every date decision and default date on the sheet uses it. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The largest due a clerk may settle; null for no limit. */
    @Column(name = "clerk_limit", precision = 15, scale = 2)
    private BigDecimal clerkLimit;

    /** The sheet's cap: a person's due-total is at most this (two decimals); null for none. */
    @Column(name = "cap", precision = 15, scale = 2)
    private BigDecimal cap;

    /** The sheet's floor: a claim's live due is at least this (two decimals). */
    @Column(name = "floor", nullable = false, precision = 15, scale = 2)
    private BigDecimal floor = DEFAULT_FLOOR;

    /** The sheet's terms: a claim is due by its date plus this many days. */
    @Column(name = "terms", nullable = false)
    private int terms = DEFAULT_TERMS;

    /** Terms (days) set per grade; a grade without its own uses the sheet's terms. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "sheet_grade_terms", joinColumns = @JoinColumn(name = "sheet_id"))
    @MapKeyColumn(name = "grade")
    @Column(name = "terms", nullable = false)
    private Map<String, Integer> gradeTerms = new TreeMap<>();

    /** The late percent a sheet starts with. */
    public static final BigDecimal DEFAULT_LATE_PCT = new BigDecimal("0.00");

    /** Days in each late period: an overdue claim is charged once for every full period it is overdue. */
    public static final int LATE_PERIOD_DAYS = 30;

    /** The sheet's late percent (two decimals): charged on an overdue claim's figure per full late period. */
    @Column(name = "late_pct", nullable = false, precision = 7, scale = 2)
    private BigDecimal latePct = DEFAULT_LATE_PCT;

    /** The sheet's rounding policy date; null (blank) for the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** From this date (on or before the sheet's today) claims opened are numbered within their period; null: off. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    protected Sheet() {
    }

    public Sheet(String id, String createdBy, Instant createdAt, LocalDate today) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.today = today;
    }

    public String getId() {
        return id;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public LocalDate getToday() {
        return today;
    }

    public void setToday(LocalDate today) {
        this.today = today;
    }

    public BigDecimal getClerkLimit() {
        return clerkLimit;
    }

    public void setClerkLimit(BigDecimal clerkLimit) {
        this.clerkLimit = clerkLimit;
    }

    public BigDecimal getCap() {
        return cap;
    }

    public void setCap(BigDecimal cap) {
        this.cap = cap;
    }

    /** A person's due-total in cents held to the cap (unchanged with no cap). */
    public long capped(long cents) {
        return cap == null ? cents : Math.min(cents, cap.movePointRight(2).longValueExact());
    }

    public BigDecimal getFloor() {
        return floor;
    }

    public void setFloor(BigDecimal floor) {
        this.floor = floor;
    }

    public int getTerms() {
        return terms;
    }

    public void setTerms(int terms) {
        this.terms = terms;
    }

    /** The terms each grade has set of its own, by grade. */
    public Map<String, Integer> getGradeTerms() {
        return Map.copyOf(gradeTerms);
    }

    /** Set a grade's own terms (days). */
    public void setGradeTerms(String grade, int terms) {
        gradeTerms.put(grade, terms);
    }

    /** The terms (days) for a grade: its own, else the sheet's. */
    public int termsFor(String grade) {
        Integer own = grade == null ? null : gradeTerms.get(grade);
        return own == null ? terms : own;
    }

    /** A live due raised to the sheet's floor; null (n/a) stays null. */
    public BigDecimal floored(BigDecimal due) {
        return due == null || floor == null || due.compareTo(floor) >= 0 ? due : floor;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    public LocalDate getPolicyDate() {
        return policyDate;
    }

    public void setPolicyDate(LocalDate policyDate) {
        this.policyDate = policyDate;
    }

    /**
     * How a claim's live figures round, by the date they round by (a claim's own date; a
     * correction's, the date of the claim it corrects): half up before the policy date, half to even
     * on or after it. A blank policy date is the sheet's today.
     */
    public RoundingMode roundingFor(LocalDate roundDate) {
        return rounding(roundDate, policyDate == null ? today : policyDate);
    }

    /** Half up for a date before the policy date, half to even on or after it (or with no date). */
    public static RoundingMode rounding(LocalDate roundDate, LocalDate policy) {
        return roundDate != null && policy != null && roundDate.isBefore(policy) ? RoundingMode.HALF_UP
                : RoundingMode.HALF_EVEN;
    }

    public BigDecimal getLatePct() {
        return latePct;
    }

    public void setLatePct(BigDecimal latePct) {
        this.latePct = latePct;
    }

    /**
     * A claim's figure with its late charge on top: when the claim is OPEN and overdue (its due-by,
     * fixed when it was created, is before the sheet's today), the late percent of the figure for every full 30 days it
     * is overdue, rounded to two decimals by the claim's date (see {@link #roundingFor}). The figure itself (null: n/a) is unchanged
     * otherwise.
     */
    public BigDecimal withLateCharge(BigDecimal figure, boolean open, LocalDate claimDate, LocalDate dueBy) {
        return figure == null ? null : figure.add(lateCharge(figure, open, dueBy, today, latePct, roundingFor(claimDate)));
    }

    /** The late charge on a figure; zero when the claim is not OPEN and overdue a full period. */
    public static BigDecimal lateCharge(BigDecimal figure, boolean open, LocalDate dueBy, LocalDate today,
            BigDecimal latePct, RoundingMode rounding) {
        BigDecimal none = BigDecimal.ZERO.setScale(2);
        if (figure == null || !open || today == null || latePct == null || latePct.signum() == 0) {
            return none;
        }
        if (!dueBy.isBefore(today)) {
            return none;
        }
        long periods = ChronoUnit.DAYS.between(dueBy, today) / LATE_PERIOD_DAYS;
        if (periods == 0) {
            return none;
        }
        return figure.multiply(latePct).multiply(BigDecimal.valueOf(periods)).movePointLeft(2)
                .setScale(2, rounding);
    }
}
