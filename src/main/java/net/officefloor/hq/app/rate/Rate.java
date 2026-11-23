package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.history.HistoryListener;

/** A sheet's rate for one grade: a percent with two decimals, in force from its from-date (none: from the start). */
@Entity
@EntityListeners(HistoryListener.class)
@Table(name = "rate")
public class Rate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "grade", nullable = false)
    private String grade;

    @Column(name = "rate", nullable = false, precision = 7, scale = 2)
    private BigDecimal rate;

    /** The first day the rate is in force; null when it applies from the beginning of time. */
    @Column(name = "from_date")
    private LocalDate fromDate;

    /** The last day the rate is in force (inclusive); null when it has no end. */
    @Column(name = "to_date")
    private LocalDate toDate;

    /** The rate's version: how many values it has had for its grade and from-date, the newest
     *  (this one) in force; the older ones are kept as {@link RateVersion}s. */
    @Column(name = "version", nullable = false)
    private int version = 1;

    protected Rate() {
    }

    public Rate(String sheetId, String grade, LocalDate fromDate, LocalDate toDate, BigDecimal rate) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.fromDate = fromDate;
        this.toDate = toDate;
        this.rate = rate;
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

    public LocalDate getFromDate() {
        return fromDate;
    }

    public LocalDate getToDate() {
        return toDate;
    }

    public void setToDate(LocalDate toDate) {
        this.toDate = toDate;
    }

    /** Whether the rate has started by the given day (its from-date is on or before it); the rate
     *  that would apply on a day is the started one with the latest from-date. */
    public boolean appliesOn(LocalDate day) {
        return fromDate == null || !fromDate.isAfter(day);
    }

    /** Whether the rate has ended before the given day (its to-date is before it). */
    public boolean endedBy(LocalDate day) {
        return toDate != null && toDate.isBefore(day);
    }

    /** The due on an amount at this rate: amount times the percent, / 100, rounded to two decimals
     *  the given way (half up or half to even, symmetric about zero). */
    public BigDecimal dueOn(BigDecimal amount, java.math.RoundingMode rounding) {
        return amount.multiply(rate).movePointLeft(2).setScale(2, rounding);
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public void setRate(BigDecimal rate) {
        this.rate = rate;
    }
}
