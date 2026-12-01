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

    /** The late percent (two decimals): an overdue claim gains it of its figure per full 30 days overdue; 0.00 until changed. */
    @Column(name = "late_pct", nullable = false, precision = 7, scale = 2)
    private BigDecimal latePct = new BigDecimal("0.00");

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

    public BigDecimal getLatePct() {
        return latePct;
    }

    public void setLatePct(BigDecimal latePct) {
        this.latePct = latePct;
    }
}
