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

    /** The sheet's "today": every date decision and default date in the app uses this. */
    @Column(name = "today_date", nullable = false)
    private LocalDate today;

    /** The last claim number given out on this sheet (0 before any claim is opened). */
    @Column(name = "last_claim_number", nullable = false)
    private long lastClaimNumber;

    /** The most a clerk may settle a claim's due for (two decimals); null: no limit. */
    @Column(name = "clerk_limit", precision = 19, scale = 2)
    private BigDecimal clerkLimit;

    /** The least a claim's live due may be (two decimals). */
    @Column(name = "due_floor", nullable = false, precision = 19, scale = 2)
    private BigDecimal floor = new BigDecimal("1.00");

    /** The most a person's due-total may be (two decimals); null: no cap. */
    @Column(name = "due_cap", precision = 19, scale = 2)
    private BigDecimal cap;

    /** The sheet's terms: a claim is due by its date plus this many days. */
    @Column(name = "terms_days", nullable = false)
    private int terms = 14;

    /** The sheet's late percent (two decimals): an overdue claim's due gains this percent of its
     *  figure for every full 30 days it is overdue. */
    @Column(name = "late_pct", nullable = false, precision = 19, scale = 2)
    private BigDecimal latePct = new BigDecimal("0.00");

    /** The sheet's rounding policy date: a claim dated before it rounds half up, one dated on or
     *  after it half to even. Null (blank): the policy date is the sheet's today. */
    @Column(name = "policy_date")
    private LocalDate policyDate;

    /** Claims opened on or after this date (by the sheet's today) are numbered within their period;
     *  null (blank): off, every claim takes the sheet-wide number. */
    @Column(name = "period_numbering_from")
    private LocalDate periodNumberingFrom;

    protected Sheet() {
    }

    public Sheet(String id, String createdBy) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
        this.today = LocalDate.now();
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

    public BigDecimal getFloor() {
        return floor;
    }

    public void setFloor(BigDecimal floor) {
        this.floor = floor;
    }

    public BigDecimal getCap() {
        return cap;
    }

    public void setCap(BigDecimal cap) {
        this.cap = cap;
    }

    public int getTerms() {
        return terms;
    }

    public void setTerms(int terms) {
        this.terms = terms;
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

    /** The policy date in force: the one set, else the sheet's today. */
    public LocalDate policyDateInForce() {
        return policyDate != null ? policyDate : today;
    }

    public LocalDate getPeriodNumberingFrom() {
        return periodNumberingFrom;
    }

    public void setPeriodNumberingFrom(LocalDate periodNumberingFrom) {
        this.periodNumberingFrom = periodNumberingFrom;
    }

    /** Whether a claim opened now is numbered within its period: the setting is a date and the
     *  sheet's today is on or after it. */
    public boolean numbersByPeriod() {
        return periodNumberingFrom != null && !today.isBefore(periodNumberingFrom);
    }

    /** Give out the sheet's next claim number. */
    public long nextClaimNumber() {
        return ++lastClaimNumber;
    }
}
