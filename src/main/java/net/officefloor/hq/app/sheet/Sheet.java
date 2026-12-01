package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** A sheet, identified by the id a person types. Everything else is kept per sheet. */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's "today": every date decision and default date on the sheet uses it. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given on this sheet (0 when none yet); numbers are never reused. */
    @Column(name = "last_claim_number", nullable = false)
    private long lastClaimNumber;

    /** The clerk limit: a clerk settles only a claim whose due is at or below it; null for no limit. */
    @Column(name = "clerk_limit", precision = 17, scale = 2)
    private BigDecimal clerkLimit;

    /** The floor: a claim's live due is at least it (two decimals); 1.00 until changed. */
    @Column(name = "floor_due", nullable = false, precision = 17, scale = 2)
    private BigDecimal floor = new BigDecimal("1.00");

    /** The terms: a claim's due-by is its date plus this many days; 14 until changed. */
    @Column(name = "terms_days", nullable = false)
    private int terms = 14;

    /** The terms of grade A, B and C (whole days); null: the grade uses the sheet's terms. */
    @Column(name = "terms_a_days")
    private Integer termsA;

    @Column(name = "terms_b_days")
    private Integer termsB;

    @Column(name = "terms_c_days")
    private Integer termsC;

    /** The late percent (two decimals): an overdue claim gains it of its figure per full 30 days overdue; 0.00 until changed. */
    @Column(name = "late_pct", nullable = false, precision = 7, scale = 2)
    private BigDecimal latePct = new BigDecimal("0.00");

    /** The rounding policy date: a claim dated before it rounds half up, on or after it half to even; null: the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** Period numbering from: on or after this date (the sheet's today) a claim opened is numbered within its period; null: off. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** The cap: a person's due-total is at most it (two decimals); null for no cap. */
    @Column(name = "cap_due", precision = 17, scale = 2)
    private BigDecimal cap;

    protected Sheet() {
    }

    public Sheet(String id, Instant createdAt, LocalDate today) {
        this.id = id;
        this.createdAt = createdAt;
        this.today = today;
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

    /** Takes the sheet's next claim number: one more than the last one given. */
    public long takeClaimNumber() {
        return ++lastClaimNumber;
    }

    public BigDecimal getClerkLimit() {
        return clerkLimit;
    }

    public void setClerkLimit(BigDecimal clerkLimit) {
        this.clerkLimit = clerkLimit;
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

    /** The grade's own terms (A, B or C), or null when it has none (then the sheet's terms). */
    public Integer getGradeTerms(String grade) {
        return switch (grade == null ? "" : grade) {
            case "A" -> termsA;
            case "B" -> termsB;
            case "C" -> termsC;
            default -> null;
        };
    }

    /** Sets the grade's own terms (A, B or C); null: it uses the sheet's terms. */
    public void setGradeTerms(String grade, Integer days) {
        switch (grade) {
            case "A" -> termsA = days;
            case "B" -> termsB = days;
            case "C" -> termsC = days;
            default -> throw new IllegalArgumentException("no such grade: " + grade);
        }
    }

    /** The terms in force for the grade: its own, else the sheet's. */
    public int termsFor(String grade) {
        Integer own = getGradeTerms(grade);
        return own == null ? terms : own;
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

    /** The policy date in force: the one set, or the sheet's today when blank. */
    public LocalDate policyDateInForce() {
        return policyDate == null ? today : policyDate;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    /** Whether a claim opened now is numbered within its period: the setting is a date and today is on or after it. */
    public boolean numbersByPeriod() {
        return periodNumberingFrom != null && !today.isBefore(periodNumberingFrom);
    }

    public BigDecimal getCap() {
        return cap;
    }

    public void setCap(BigDecimal cap) {
        this.cap = cap;
    }
}
