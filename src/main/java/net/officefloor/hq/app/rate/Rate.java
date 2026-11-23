package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A sheet's rate for one grade: a percent with two decimals, in force from its from-date (none: from the start). */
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

    @Column(name = "rate", nullable = false, precision = 7, scale = 2)
    private BigDecimal rate;

    /** The first day the rate is in force; null when it applies from the beginning of time. */
    @Column(name = "from_date")
    private LocalDate fromDate;

    protected Rate() {
    }

    public Rate(String sheetId, String grade, LocalDate fromDate, BigDecimal rate) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.fromDate = fromDate;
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

    /** Whether the rate is in force on the given day (its from-date is on or before it). */
    public boolean appliesOn(LocalDate day) {
        return fromDate == null || !fromDate.isAfter(day);
    }

    /** The due on an amount at this rate: amount times the percent, / 100, rounded half to even to
     *  two decimals. */
    public BigDecimal dueOn(BigDecimal amount) {
        return amount.multiply(rate).movePointLeft(2).setScale(2, java.math.RoundingMode.HALF_EVEN);
    }

    /** The live due on an amount at this rate, raised to the sheet's floor when below it. */
    public BigDecimal dueOn(BigDecimal amount, BigDecimal floor) {
        BigDecimal due = dueOn(amount);
        // A correction (a negative amount) has no floor.
        return amount.signum() < 0 ? due : floor != null && due.compareTo(floor) < 0 ? floor.setScale(2) : due;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public void setRate(BigDecimal rate) {
        this.rate = rate;
    }
}
