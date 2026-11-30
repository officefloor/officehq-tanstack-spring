package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A sheet's rate for a grade from a date (null: from the beginning of time): a percent with two decimals. */
@Entity
@Table(name = "rate")
public class Rate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(nullable = false)
    private String grade;

    /** The first date the rate applies; null when it applies from the beginning of time. */
    @Column(name = "from_date")
    private LocalDate from;

    /** The last date the rate applies; null when it has no end. */
    @Column(name = "to_date")
    private LocalDate to;

    @Column(nullable = false, precision = 7, scale = 2)
    private BigDecimal pct;

    /** The rate's version count: the number of its newest version (this row); older ones are kept as
     *  {@link RateVersion}s. */
    @Column(nullable = false)
    private int version = 1;

    /** Set for a forward-only rate (saved with a from-date on or after the sheet's today): the
     *  highest claim mark there was when it was saved; it applies only to claims marked above it.
     *  Null: it applies to every claim. */
    @Column(name = "forward_after")
    private Long forwardAfter;

    protected Rate() {
    }

    public Rate(String sheetId, String grade, LocalDate from, LocalDate to, BigDecimal pct) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.from = from;
        this.to = to;
        this.pct = pct;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getGrade() {
        return grade;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    public void setTo(LocalDate to) {
        this.to = to;
    }

    /** Whether the rate has ended by the date (its to-date is before it). */
    public boolean endedBy(LocalDate date) {
        return to != null && to.isBefore(date);
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public BigDecimal getPct() {
        return pct;
    }

    public void setPct(BigDecimal pct) {
        this.pct = pct;
    }

    public Long getForwardAfter() {
        return forwardAfter;
    }

    public void setForwardAfter(Long forwardAfter) {
        this.forwardAfter = forwardAfter;
    }

    /** Whether the rate applies to the claim with this added mark: every claim unless forward-only,
     *  else only those added after it was saved. A null mark (no claim in view) is always applied. */
    public boolean appliesToClaim(Long addedMark) {
        return forwardAfter == null || addedMark == null || addedMark > forwardAfter;
    }

    /** Whether the rate applies on the date (its from-date is none or on or before it). */
    public boolean appliesOn(LocalDate date) {
        return from == null || !from.isAfter(date);
    }
}
