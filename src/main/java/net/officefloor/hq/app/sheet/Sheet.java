package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** A sheet, chosen by its id. Everything else in the app is kept per sheet. */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's today: the date every date-dependent decision on this sheet uses. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given out on this sheet (0 before the first claim is opened). */
    @Column(name = "last_claim_number", nullable = false)
    private long lastClaimNumber;

    /** The clerk limit: a clerk settles a claim only when its due is at or below it; none: no limit. */
    @Column(name = "clerk_limit", precision = 19, scale = 2)
    private BigDecimal clerkLimit;

    /** The floor: a claim's live due is at least it. */
    @Column(name = "due_floor", nullable = false, precision = 19, scale = 2)
    private BigDecimal floor = new BigDecimal("1.00");

    /** The cap: a person's due-total is at most it; none: no cap. */
    @Column(name = "due_cap", precision = 19, scale = 2)
    private BigDecimal cap;

    /** The terms, in days: a claim's due-by is its date plus them. */
    @Column(name = "terms_days", nullable = false)
    private int terms = 14;

    /** Grade A's own terms, in days; none: the sheet's terms. */
    @Column(name = "terms_days_a")
    private Integer termsA;

    /** Grade B's own terms, in days; none: the sheet's terms. */
    @Column(name = "terms_days_b")
    private Integer termsB;

    /** Grade C's own terms, in days; none: the sheet's terms. */
    @Column(name = "terms_days_c")
    private Integer termsC;

    /** The late percent: an overdue claim's due gains it of its figure for every full 30 days overdue. */
    @Column(name = "late_pct", nullable = false, precision = 19, scale = 2)
    private BigDecimal latePct = new BigDecimal("0.00");

    /**
     * The policy date: a claim dated before it rounds half up, one dated on or after it rounds half to
     * even; none: the policy date is the sheet's today.
     */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /**
     * Period numbering from: while set and the sheet's today is on or after it, a claim opened is
     * numbered within its period; none: off.
     */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    protected Sheet() {
    }

    public Sheet(String id) {
        this.id = id;
        this.createdAt = Instant.now();
        this.today = LocalDate.now();
    }

    public String getId() {
        return id;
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

    /** Give out the next claim number on this sheet. */
    public long takeNextClaimNumber() {
        return ++lastClaimNumber;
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

    /** A grade's own terms (days); none: it has none, and uses the sheet's terms. */
    public Integer getGradeTerms(String grade) {
        return switch (grade == null ? "" : grade) {
            case "A" -> termsA;
            case "B" -> termsB;
            case "C" -> termsC;
            default -> null;
        };
    }

    /** Give a grade (A, B or C) its own terms (days), or none: the sheet's terms. */
    public void setGradeTerms(String grade, Integer days) {
        switch (grade) {
            case "A" -> termsA = days;
            case "B" -> termsB = days;
            case "C" -> termsC = days;
            default -> throw new IllegalArgumentException("no such grade: " + grade);
        }
    }

    /** The terms (days) for a grade: its own, else the sheet's. */
    public int termsFor(String grade) {
        Integer own = getGradeTerms(grade);
        return own != null ? own : terms;
    }

    public BigDecimal getLatePct() {
        return latePct;
    }

    public void setLatePct(BigDecimal latePct) {
        this.latePct = latePct;
    }

    public LocalDate getPolicyDate() {
        return policyDate;
    }

    public void setPolicyDate(LocalDate policyDate) {
        this.policyDate = policyDate;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    /** Whether period numbering is in force: its from-date set and the sheet's today on or after it. */
    public boolean periodNumberingInForce() {
        return periodNumberingFrom != null && !today.isBefore(periodNumberingFrom);
    }

    /** The policy date in force: the one set, else the sheet's today. */
    public LocalDate effectivePolicyDate() {
        return policyDate != null ? policyDate : today;
    }
}
