package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A sheet's rate for a grade: a percent with two decimals, applying from its from-date (none: from the
 * beginning of time).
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

    @Column(name = "pct", nullable = false, precision = 9, scale = 2)
    private BigDecimal pct;

    /** The first day the rate applies; none means from the beginning of time. */
    @Column(name = "from_date")
    private LocalDate fromDate;

    /** The last day the rate applies; none means it applies on with no end. */
    @Column(name = "to_date")
    private LocalDate toDate;

    /** How many versions the rate has: this, its newest, and those it replaced (1 when set once). */
    @Column(name = "version", nullable = false)
    private int version = 1;

    /**
     * How far up the sheet's parent chain this rate comes from: 0 its own sheet's, 1 the parent's, 2 the
     * parent's parent, 3 the one above that. Never stored.
     */
    @Transient
    private int level;

    protected Rate() {
    }

    /** A copy of this rate, not stored, as inherited from {@code level} sheets up the parent chain. */
    public Rate inherited(int level) {
        Rate copy = new Rate(sheetId, grade, pct, fromDate);
        copy.id = id;
        copy.toDate = toDate;
        copy.version = version;
        copy.level = level;
        return copy;
    }

    public int getLevel() {
        return level;
    }

    public Rate(String sheetId, String grade, BigDecimal pct, LocalDate fromDate) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.pct = pct;
        this.fromDate = fromDate;
    }

    public LocalDate getFromDate() {
        return fromDate;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public LocalDate getToDate() {
        return toDate;
    }

    public void setToDate(LocalDate toDate) {
        this.toDate = toDate;
    }

    /** Whether the date is on or before this rate's to-date (always, with none). */
    public boolean runsThrough(LocalDate date) {
        return toDate == null || !toDate.isBefore(date);
    }

    /** Whether this rate applies on the given date (its from-date is on or before it). */
    public boolean appliesOn(LocalDate date) {
        return fromDate == null || !fromDate.isAfter(date);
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

    public BigDecimal getPct() {
        return pct;
    }

    public void setPct(BigDecimal pct) {
        this.pct = pct;
    }
}
