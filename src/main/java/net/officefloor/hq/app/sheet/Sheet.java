package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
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

    /** The terms: a claim's due-by is its date plus this many days; starts at 14. */
    @Column(name = "terms_days", nullable = false)
    private int terms = DEFAULT_TERMS;

    public static final int DEFAULT_TERMS = 14;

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

    public int getTerms() { return terms; }

    public void setTerms(int terms) { this.terms = terms; }

    /** A claim's live due on an amount at a rate (percent): amount × rate ÷ 100, rounded half to
     *  even to two decimals, and at least the floor. */
    public static BigDecimal liveDue(BigDecimal amount, BigDecimal pct, BigDecimal floor) {
        BigDecimal due = amount.multiply(pct).movePointLeft(2).setScale(2, java.math.RoundingMode.HALF_EVEN);
        return floor != null && due.compareTo(floor) < 0 ? floor.setScale(2) : due;
    }

    public long getLastClaimNumber() { return lastClaimNumber; }
}
