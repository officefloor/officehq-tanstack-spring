package net.officefloor.hq.app.rates;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.people.Grade;

/** A rate a sheet sets for a grade: a percent with two decimals, in force from its from-date (null: from the beginning)
 *  through its to-date (null: until the next rate of the grade). */
@Entity
@Table(name = "rate")
public class Rate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "grade", nullable = false)
    private Grade grade;

    @Column(name = "from_date")
    private LocalDate fromDate;

    @Column(name = "to_date")
    private LocalDate toDate;

    @Column(name = "rate", nullable = false, precision = 7, scale = 2)
    private BigDecimal rate;

    /** How many versions the rate has; this row holds the newest, the one in force. */
    @Column(name = "version", nullable = false)
    private int version = 1;

    /** Forward-only (saved with a from-date on or after the sheet's today): its place in the order claims are added and
     *  forward-only rates saved, when it was saved; it applies only to claims added after. Null: applies to every claim. */
    @Column(name = "forward_seq")
    private Long forwardSeq;

    protected Rate() {}

    public Rate(String sheetId, Grade grade, LocalDate from, BigDecimal rate) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.fromDate = from;
        this.rate = rate;
    }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public Grade getGrade() { return grade; }
    public LocalDate getFrom() { return fromDate; }
    public LocalDate getTo() { return toDate; }

    public void setTo(LocalDate to) { this.toDate = to; }

    /** Whether this rate has ended by {@code on}: it has a to-date and {@code on} is after it. */
    public boolean endedBy(LocalDate on) {
        return toDate != null && on.isAfter(toDate);
    }
    public BigDecimal getRate() { return rate; }

    public Long getForwardSeq() { return forwardSeq; }

    public void setForwardSeq(Long forwardSeq) { this.forwardSeq = forwardSeq; }

    /** Whether this rate may apply to a claim added at {@code addedSeq}: it is not forward-only, or the claim was added
     *  after it was saved. */
    public boolean appliesTo(long addedSeq) {
        return forwardSeq == null || addedSeq > forwardSeq;
    }

    public void setRate(BigDecimal rate) { this.rate = rate; }

    public int getVersion() { return version; }

    /** Make this row a new, newest version (the caller keeps the one it replaces). */
    public void nextVersion() { this.version++; }

    /** Make the older version {@code v} (the one before the newest) this row's newest again, the one in force. */
    public void restore(RateVersion v) {
        this.rate = v.getRate();
        this.toDate = v.getTo();
        this.version = v.getVersion();
    }

    /** Whether this rate could apply on {@code on}: it has no from-date, or its from-date is on or before it. */
    public boolean appliesOn(LocalDate on) {
        return fromDate == null || !fromDate.isAfter(on);
    }
}
