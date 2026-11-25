package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** A sheet: the unit everything else in the app is kept under. */
@Entity
@Table(name = "sheet")
public class Sheet {

    @Id
    private String id;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** The sheet's today: every date-dependent decision and default date uses it, never the clock. */
    @Column(name = "today", nullable = false)
    private LocalDate today;

    /** The last claim number given out on this sheet (0 before the first). */
    @Column(name = "last_claim_number", nullable = false)
    private long lastClaimNumber;

    /** The clerk limit: a clerk settles only a claim whose due is at or below it; null for no limit. */
    @Column(name = "clerk_limit", precision = 14, scale = 2)
    private BigDecimal clerkLimit;

    /** The floor: a claim's live due is at least this. */
    @Column(name = "floor", nullable = false, precision = 14, scale = 2)
    private BigDecimal floor = new BigDecimal("1.00");

    /** The terms: a claim's due-by is its date plus this many days. */
    @Column(name = "terms", nullable = false)
    private int terms = 14;

    /** Grade A's own terms (none: the sheet's terms). */
    @Column(name = "terms_a")
    private Integer termsA;

    /** Grade B's own terms (none: the sheet's terms). */
    @Column(name = "terms_b")
    private Integer termsB;

    /** Grade C's own terms (none: the sheet's terms). */
    @Column(name = "terms_c")
    private Integer termsC;

    /** The late percent: an overdue claim's due gains this percent of its figure per full 30 days overdue. */
    @Column(name = "late_pct", nullable = false, precision = 14, scale = 2)
    private BigDecimal latePct = new BigDecimal("0.00");

    /** The rounding policy date (none: the sheet's today). */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** Period numbering from this date: claims opened while the sheet's today is on or after it are numbered within their period (none: off). */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    /** The cap on a person's due-total (none: no cap). */
    @Column(name = "cap", precision = 14, scale = 2)
    private BigDecimal cap;

    protected Sheet() {}

    public Sheet(String id, String createdBy) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
        this.today = LocalDate.now();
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

    public int getTerms() { return terms; }

    public void setTerms(int terms) { this.terms = terms; }

    /** A grade's own terms; none when it has none (it uses the sheet's terms). */
    public Integer getGradeTerms(String grade) {
        return switch (grade) {
            case "A" -> termsA;
            case "B" -> termsB;
            case "C" -> termsC;
            default -> null;
        };
    }

    /** Sets a grade's own terms (none: it uses the sheet's terms). */
    public void setGradeTerms(String grade, Integer days) {
        switch (grade) {
            case "A" -> termsA = days;
            case "B" -> termsB = days;
            case "C" -> termsC = days;
            default -> throw new IllegalArgumentException("No grade " + grade);
        }
    }

    /** The terms in force for a grade: its own, else the sheet's. */
    public int termsFor(String grade) {
        Integer own = grade == null ? null : getGradeTerms(grade);
        return own != null ? own : terms;
    }

    public BigDecimal getLatePct() { return latePct; }

    public void setLatePct(BigDecimal latePct) { this.latePct = latePct; }

    /** Gives out the sheet's next claim number. */
    public long takeClaimNumber() { return ++lastClaimNumber; }

    public LocalDate getPolicyDate() { return policyDate; }

    public void setPolicyDate(LocalDate policyDate) { this.policyDate = policyDate; }

    public LocalDate getPeriodNumberingFrom() { return periodNumberingFrom; }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) { this.periodNumberingFrom = periodNumberingFrom; }

    /** Whether a claim opened now is numbered within its period: the setting is a date, and today is on or after it. */
    public boolean periodNumberingOn() {
        return periodNumberingFrom != null && !today.isBefore(periodNumberingFrom);
    }

    /** The policy date in force: the one set, else the sheet's today. */
    public LocalDate policyDateInForce() { return policyDate != null ? policyDate : today; }

    public BigDecimal getCap() { return cap; }

    public void setCap(BigDecimal cap) { this.cap = cap; }

    /** A due-total held to the cap: at most the cap when one is set; none stays none. */
    public BigDecimal capped(BigDecimal dueTotal) {
        return dueTotal == null || cap == null ? dueTotal : dueTotal.min(cap);
    }
}
