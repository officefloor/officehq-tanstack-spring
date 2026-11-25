package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A sheet's rate for a grade: a percent with two decimals, in force from its from-date (none: from the
 *  beginning of time) until the grade's next later from-date. */
@Entity
@Table(name = "rate")
public class Rate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "grade", nullable = false)
    private String grade;

    @Column(name = "pct", nullable = false, precision = 14, scale = 2)
    private BigDecimal pct;

    /** The first date the rate applies to; null when it applies from the beginning of time. */
    @Column(name = "from_date")
    private LocalDate fromDate;

    /** The last date the rate applies to; null when it has no end. */
    @Column(name = "to_date")
    private LocalDate toDate;

    /** Set when the rate was saved forward-only (a from-date on or after the sheet's today): the
     *  highest claim id there was then. It applies only to claims added after it (a higher added id);
     *  null: it applies to every claim. */
    @Column(name = "forward_after")
    private Long forwardAfter;

    /** The rate's older versions, newest first, as {@link RateChain} hands them out (never stored here):
     *  a claim that a forward-only version does not apply to takes the newest older one that does. */
    @jakarta.persistence.Transient
    private java.util.List<Rate> earlier = java.util.List.of();

    /** The rate's version count: the newest version's number (1 for a rate never replaced). */
    @Column(name = "version_no", nullable = false)
    private int versionNo = 1;

    /** How many levels up the sheet chain the rate comes from: 0 for the sheet's own, 1 for its
     *  parent's, and so on. Never stored: set on the detached copies {@link RateChain} hands out. */
    @jakarta.persistence.Transient
    private int level;

    protected Rate() {}

    public Rate(String sheetId, String grade, LocalDate fromDate, BigDecimal pct) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.fromDate = fromDate;
        this.pct = pct;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public String getGrade() { return grade; }

    public LocalDate getFromDate() { return fromDate; }

    public LocalDate getToDate() { return toDate; }

    public void setToDate(LocalDate toDate) { this.toDate = toDate; }

    /** Whether the rate has ended before the date (its to-date is before it). */
    public boolean endedBefore(LocalDate date) { return toDate != null && toDate.isBefore(date); }

    public BigDecimal getPct() { return pct; }

    public int getLevel() { return level; }

    /** A detached copy of the rate as inherited from a sheet {@code level} levels up. */
    public Rate inherited(int level) {
        Rate copy = new Rate(sheetId, grade, fromDate, pct);
        copy.toDate = toDate;
        copy.versionNo = versionNo;
        copy.level = level;
        copy.forwardAfter = forwardAfter;
        copy.earlier = earlier.stream().map(e -> e.inherited(level)).toList();
        return copy;
    }

    /** A detached copy of the rate with these older versions (newest first). */
    public Rate withEarlier(java.util.List<Rate> earlier) {
        Rate copy = inherited(level);
        copy.earlier = java.util.List.copyOf(earlier);
        return copy;
    }

    public Long getForwardAfter() { return forwardAfter; }

    public void setForwardAfter(Long forwardAfter) { this.forwardAfter = forwardAfter; }

    public java.util.List<Rate> getEarlier() { return earlier; }

    /** Whether this version applies to a claim added with {@code addedSeq} (null: no particular claim,
     *  the rate in force regardless of when claims were added). */
    public boolean appliesTo(Long addedSeq) {
        return forwardAfter == null || addedSeq == null || addedSeq > forwardAfter;
    }

    /** The version of the rate that applies to a claim added with {@code addedSeq}: the newest that
     *  applies to it (null: none does, so the rate does not apply to that claim at all). */
    public Rate versionFor(Long addedSeq) {
        if (appliesTo(addedSeq)) {
            return this;
        }
        for (Rate e : earlier) {
            if (e.appliesTo(addedSeq)) {
                return e;
            }
        }
        return null;
    }

    public int getVersionNo() { return versionNo; }

    /** Keeps the current value as an older version and makes the rate's next version the newest. */
    public void nextVersion() { versionNo++; }

    public void setPct(BigDecimal pct) { this.pct = pct; }

    /** Makes an older version the newest again (its newer one withdrawn). */
    public void restore(RateVersion v) {
        this.pct = v.getPct();
        this.toDate = v.getToDate();
        this.forwardAfter = v.getForwardAfter();
        this.versionNo = v.getVersionNo();
    }
}
