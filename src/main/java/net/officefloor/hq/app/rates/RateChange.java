package net.officefloor.hq.app.rates;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One rate set, as it was set: the grade, its from- and to-date, the percent, and the sheet's today
 * when it was set (null: set before this was kept; it counts on every date). The rates as they
 * stood at the end of a date are worked out from the sets made on or before it.
 */
@Entity
@Table(name = "rate_change")
public class RateChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "grade", nullable = false)
    private String grade;

    @Column(name = "from_date")
    private LocalDate from;

    @Column(name = "to_date")
    private LocalDate to;

    @Column(name = "rate", nullable = false, precision = 7, scale = 2)
    private BigDecimal rate;

    @Column(name = "made_on")
    private LocalDate madeOn;

    /** As {@link Rate#getForwardAfter}: the rate applies only to claims with a higher id (null: to all). */
    @Column(name = "forward_after")
    private Long forwardAfter;

    /** A withdrawal that left the grade and from-date with no rate: it removes the rate from then on. */
    @Column(name = "withdrawn", nullable = false)
    private boolean withdrawn;

    protected RateChange() {
    }

    /** The rate (grade and from-date) withdrawn with no version before it: gone from {@code madeOn}. */
    public static RateChange withdrawal(Rate rate, LocalDate madeOn) {
        RateChange gone = new RateChange(rate, madeOn);
        gone.withdrawn = true;
        return gone;
    }

    public boolean isWithdrawn() {
        return withdrawn;
    }

    public RateChange(Rate rate, LocalDate madeOn) {
        this.sheetId = rate.getSheetId();
        this.grade = rate.getGrade();
        this.from = rate.getFrom();
        this.to = rate.getTo();
        this.rate = rate.getRate();
        this.madeOn = madeOn;
        this.forwardAfter = rate.getForwardAfter();
    }

    public Long getForwardAfter() {
        return forwardAfter;
    }

    public Long getId() {
        return id;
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

    public BigDecimal getRate() {
        return rate;
    }

    /** Whether the set was made while the sheet's today was on or before {@code day}. */
    public boolean madeBy(LocalDate day) {
        return madeOn == null || !madeOn.isAfter(day);
    }
}
