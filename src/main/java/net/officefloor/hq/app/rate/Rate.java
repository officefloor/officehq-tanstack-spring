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
 * One of the sheet's rates for a grade: a percent with two decimals, in force from its from-date (or
 * from the beginning of time when it has none) until the grade's next later-dated rate, or through
 * its to-date when it has one, whichever comes first. A rate is kept as versions: setting it again for
 * the same grade and from-date keeps the values it replaces as a {@link RateVersion}; the values held
 * here are always the newest version, the one in force.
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
    private LocalDate fromDate;

    @Column(name = "to_date")
    private LocalDate toDate;

    /** How many versions the rate has, its newest (the values held here, the ones in force) included. */
    @Column(name = "version", nullable = false)
    private int version = 1;

    /**
     * For a forward-only rate (saved with a from-date on or after the sheet's today): the stamp it took
     * when saved; it applies only to claims stamped after it. Null: it applies to every claim.
     */
    @Column(name = "forward_after")
    private Long forwardAfter;

    protected Rate() {
    }

    public Rate(String sheetId, String grade, LocalDate fromDate, BigDecimal pct) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.fromDate = fromDate;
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

    /** The date the rate applies from; null when it applies from the beginning of time. */
    public LocalDate getFromDate() {
        return fromDate;
    }

    /** The last date the rate applies on; null when it runs until the grade's next later-dated rate. */
    public LocalDate getToDate() {
        return toDate;
    }

    public void setToDate(LocalDate toDate) {
        this.toDate = toDate;
    }

    /** How many versions the rate has; 1 until it is set again for the same grade and from-date. */
    public int getVersion() {
        return version;
    }

    /**
     * Make the given values the rate's newest version; the values it held become the older version
     * returned (to be kept).
     */
    public RateVersion supersede(BigDecimal newPct, LocalDate newToDate, Long newForwardAfter) {
        RateVersion older = new RateVersion(id, version, pct, toDate, forwardAfter);
        version++;
        pct = newPct;
        toDate = newToDate;
        forwardAfter = newForwardAfter;
        return older;
    }

    /**
     * Withdraw the newest version: the older version given (the one just before it) becomes the newest
     * again, the one in force.
     */
    public void restore(RateVersion older) {
        version = older.getVersion();
        pct = older.getPct();
        toDate = older.getToDate();
        forwardAfter = older.getForwardAfter();
    }

    /** The stamp of a forward-only rate's newest version; null when it applies to every claim. */
    public Long getForwardAfter() {
        return forwardAfter;
    }

    public void setForwardAfter(Long forwardAfter) {
        this.forwardAfter = forwardAfter;
    }

    public BigDecimal getPct() {
        return pct;
    }

    public void setPct(BigDecimal pct) {
        this.pct = pct;
    }
}
