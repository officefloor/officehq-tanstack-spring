package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** A sheet: everything else in the app is kept per sheet. */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's today: every date decision and default date on the sheet uses it, never the clock. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** A clerk settles a claim only when its due is at or below this; null: no limit. */
    @Column(name = "clerk_limit", precision = 14, scale = 2)
    private java.math.BigDecimal clerkLimit;

    /** A claim's live due is at least this (two decimals). */
    @Column(name = "due_floor", nullable = false, precision = 14, scale = 2)
    private java.math.BigDecimal floor = new java.math.BigDecimal("1.00");

    /** The sheet's terms in days, for a grade without its own: a claim's due-by is fixed when it is created, its date plus the terms of its person's grade. */
    @Column(name = "terms", nullable = false)
    private int terms = 14;

    /** Grade A's own terms in days; null: the sheet's terms. */
    @Column(name = "terms_a")
    private Integer termsA;

    /** Grade B's own terms in days; null: the sheet's terms. */
    @Column(name = "terms_b")
    private Integer termsB;

    /** Grade C's own terms in days; null: the sheet's terms. */
    @Column(name = "terms_c")
    private Integer termsC;

    /** The sheet's late percent (two decimals): an overdue claim gains it of its figure per full 30 days overdue. */
    @Column(name = "late_pct", nullable = false, precision = 14, scale = 2)
    private java.math.BigDecimal latePct = new java.math.BigDecimal("0.00");

    /** The sheet's policy date: claims dated before it round half up, others half to even; null: the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** From this date (the sheet's today on or after it), claims opened are numbered within their period; null: off. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** A person's due-total is at most this (two decimals); null: no cap. */
    @Column(name = "due_cap", precision = 14, scale = 2)
    private java.math.BigDecimal cap;

    protected Sheet() {
    }

    public Sheet(String id, String createdBy, Instant createdAt) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.today = LocalDate.ofInstant(createdAt, java.time.ZoneId.systemDefault());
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

    public java.math.BigDecimal getClerkLimit() {
        return clerkLimit;
    }

    public void setClerkLimit(java.math.BigDecimal clerkLimit) {
        this.clerkLimit = clerkLimit;
    }

    public java.math.BigDecimal getFloor() {
        return floor;
    }

    public void setFloor(java.math.BigDecimal floor) {
        this.floor = floor;
    }

    public int getTerms() {
        return terms;
    }

    public void setTerms(int terms) {
        this.terms = terms;
    }

    /** The grade's own terms in days; null when it has none (it uses the sheet's terms). */
    public Integer getGradeTerms(String grade) {
        return switch (grade) {
            case "A" -> termsA;
            case "B" -> termsB;
            case "C" -> termsC;
            default -> null;
        };
    }

    /** Set the grade's own terms in days; null: the grade uses the sheet's terms. */
    public void setGradeTerms(String grade, Integer terms) {
        switch (grade) {
            case "A" -> termsA = terms;
            case "B" -> termsB = terms;
            case "C" -> termsC = terms;
            default -> throw new IllegalArgumentException("No such grade: " + grade);
        }
    }

    /** The terms in force for the grade: its own, else the sheet's. */
    public int termsFor(String grade) {
        Integer own = getGradeTerms(grade);
        return own != null ? own : terms;
    }

    public java.math.BigDecimal getLatePct() {
        return latePct;
    }

    public void setLatePct(java.math.BigDecimal latePct) {
        this.latePct = latePct;
    }

    public LocalDate getPolicyDate() {
        return policyDate;
    }

    public void setPolicyDate(LocalDate policyDate) {
        this.policyDate = policyDate;
    }

    /** The policy date in force: the one set, else the sheet's today. */
    public LocalDate effectivePolicyDate() {
        return policyDate != null ? policyDate : today;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    /** Whether claims opened now are numbered within their period. */
    public boolean numbersByPeriod() {
        return periodNumberingFrom != null && !today.isBefore(periodNumberingFrom);
    }

    public java.math.BigDecimal getCap() {
        return cap;
    }

    public void setCap(java.math.BigDecimal cap) {
        this.cap = cap;
    }

    /** A due-total held to the cap: the cap when above it, else the total (null, n/a, stays null). */
    public java.math.BigDecimal capped(java.math.BigDecimal dueTotal) {
        return dueTotal == null || cap == null || dueTotal.compareTo(cap) <= 0 ? dueTotal : cap.setScale(2);
    }
}
