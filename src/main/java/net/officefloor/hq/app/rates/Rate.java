package net.officefloor.hq.app.rates;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

    @Enumerated(EnumType.STRING)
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

    public void setRate(BigDecimal rate) { this.rate = rate; }

    public int getVersion() { return version; }

    /** Make this row a new, newest version (the caller keeps the one it replaces). */
    public void nextVersion() { this.version++; }

    /** Whether this rate could apply on {@code on}: it has no from-date, or its from-date is on or before it. */
    public boolean appliesOn(LocalDate on) {
        return fromDate == null || !fromDate.isAfter(on);
    }
}
