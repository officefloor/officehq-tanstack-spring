package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import net.officefloor.hq.app.person.Grade;

/**
 * The sheet's rate for a grade: a percent with two decimals, in force from its from-date (or from
 * the beginning of time when it has none) through its to-date (or with no end when it has none).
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
    private Grade grade;

    @Column(name = "pct", nullable = false, precision = 7, scale = 2)
    private BigDecimal pct;

    @Column(name = "from_date")
    private LocalDate from;

    @Column(name = "to_date")
    private LocalDate to;

    /** The number of the newest version, the one in force: also how many versions the rate has. */
    @Column(name = "version", nullable = false)
    private int version = 1;

    protected Rate() {
    }

    public Rate(String sheetId, Grade grade, LocalDate from, LocalDate to, BigDecimal pct) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.from = from;
        this.to = to;
        setPct(pct);
    }

    /** A copy of a rate (as when a sheet is cloned) at the given version. */
    public static Rate withVersion(String sheetId, Grade grade, LocalDate from, LocalDate to, BigDecimal pct,
            int version) {
        Rate r = new Rate(sheetId, grade, from, to, pct);
        r.version = version;
        return r;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Grade getGrade() {
        return grade;
    }

    /** The first day the rate applies; null when it applies from the beginning of time. */
    public LocalDate getFrom() {
        return from;
    }

    /** The last day the rate applies; null when it has no end. */
    public LocalDate getTo() {
        return to;
    }

    public void setTo(LocalDate to) {
        this.to = to;
    }

    public int getVersion() {
        return version;
    }

    /** Makes the given value the rate's newest version, the one in force. */
    public void addVersion(BigDecimal pct, LocalDate to) {
        setPct(pct);
        setTo(to);
        version++;
    }

    /** Drops the newest version, making the given value (the version before it) the one in force again. */
    public void withdrawVersion(BigDecimal pct, LocalDate to) {
        setPct(pct);
        setTo(to);
        version--;
    }

    public BigDecimal getPct() {
        return pct;
    }

    public void setPct(BigDecimal pct) {
        this.pct = pct.setScale(2, RoundingMode.UNNECESSARY);
    }
}
