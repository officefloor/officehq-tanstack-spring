package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One of the sheet's rates for a grade: a percent with two decimals, in force from its from-date
 * (none: from the beginning of time) until the grade's next rate, and no further than its to-date
 * (none: no end), both days included.
 */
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

    @Column(name = "pct", nullable = false, precision = 7, scale = 2)
    private BigDecimal pct;

    @Column(name = "from_date")
    private LocalDate from;

    @Column(name = "to_date")
    private LocalDate to;

    /** Which version this is: 1 for the first, one more each time it is set again (the newest is in force). */
    @Column(name = "version", nullable = false)
    private int version = 1;

    /**
     * For a forward-only version (saved with a from-date on or after the sheet's today): the claim
     * sequence's value when it was saved, so it applies only to claims added after it (a larger
     * {@code added_seq}). None: it applies to every claim.
     */
    @Column(name = "forward_after")
    private Long forwardAfter;

    protected Rate() {}

    public Rate(String sheetId, String grade, LocalDate from, LocalDate to, BigDecimal pct) {
        this(sheetId, grade, from, to, pct, null);
    }

    public Rate(String sheetId, String grade, LocalDate from, LocalDate to, BigDecimal pct, Long forwardAfter) {
        this.forwardAfter = forwardAfter;
        this.sheetId = sheetId;
        this.grade = grade;
        this.from = from;
        this.to = to;
        this.pct = pct;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public String getGrade() { return grade; }

    public LocalDate getFrom() { return from; }

    public LocalDate getTo() { return to; }

    public void setTo(LocalDate to) { this.to = to; }

    /** Whether the rate still applies on {@code date}: it has no to-date, or the date is not after it. */
    public boolean appliesThrough(LocalDate date) {
        return to == null || !date.isAfter(to);
    }

    public BigDecimal getPct() { return pct; }

    public void setPct(BigDecimal pct) { this.pct = pct; }

    public int getVersion() { return version; }

    public Long getForwardAfter() { return forwardAfter; }

    /**
     * Whether a version saved with {@code forwardAfter} applies to a claim added under
     * {@code addedSeq}: always when it is not forward-only; otherwise only when the claim was added
     * after it was saved (a claim with no number yet counts as added after).
     */
    public static boolean appliesToClaim(Long forwardAfter, Long addedSeq) {
        return forwardAfter == null || addedSeq == null || addedSeq > forwardAfter;
    }

    /**
     * Makes {@code pct} and {@code to} the newest version (the one in force), one after the
     * current one, which the caller keeps as an older version.
     */
    public void newVersion(BigDecimal pct, LocalDate to, Long forwardAfter) {
        this.forwardAfter = forwardAfter;
        this.pct = pct;
        this.to = to;
        this.version++;
    }

    /** Makes the older version {@code v} (the one just before this) the newest again, in force. */
    public void restore(RateVersion v) {
        this.pct = v.getPct();
        this.to = v.getTo();
        this.forwardAfter = v.getForwardAfter();
        this.version = v.getVersion();
    }
}
