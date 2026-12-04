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
 * One of the sheet's rates for a grade: a percent with two decimals, 0.00 or more, applying from
 * its from-date (null: from the beginning of time) through its to-date (null: with no end). Kept as
 * versions: this row is the newest, in force; every version is kept in {@link RateVersion}.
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

    @Column(name = "from_date")
    private LocalDate from;

    @Column(name = "to_date")
    private LocalDate to;

    @Column(name = "rate", nullable = false, precision = 7, scale = 2)
    private BigDecimal rate;

    /** How many versions the rate has; the newest (this row's percent and to-date) is in force. */
    @Column(name = "versions", nullable = false)
    private int versions = 1;

    /**
     * Forward-only: the highest claim id there was when the rate was saved with a from-date on or
     * after the sheet's today; only claims added since (a higher id) take it. Null: every claim does.
     */
    @Column(name = "forward_after")
    private Long forwardAfter;

    protected Rate() {
    }

    public Rate(String sheetId, String grade, LocalDate from, BigDecimal rate) {
        this.sheetId = sheetId;
        this.grade = grade;
        this.from = from;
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

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    public void setTo(LocalDate to) {
        this.to = to;
    }

    /** Whether the date is after this rate's to-date (it has ended by then); never when it has none. */
    public boolean endedBy(LocalDate date) {
        return to != null && date.isAfter(to);
    }

    public BigDecimal getRate() {
        return rate;
    }

    public void setRate(BigDecimal rate) {
        this.rate = rate;
    }

    public int getVersions() {
        return versions;
    }

    /**
     * Sets a new version: the value it replaces stays kept as an older version (in rate_version),
     * and this becomes the newest, the one in force.
     */
    public void newVersion(BigDecimal rate, LocalDate to) {
        this.versions++;
        this.rate = rate;
        this.to = to;
    }

    /**
     * Withdraws the newest version: the one before it (its percent and to-date) is in force again.
     */
    public void backTo(RateVersion previous) {
        this.versions = previous.getVersion();
        this.rate = previous.getRate();
        this.to = previous.getTo();
    }

    /** Whether this rate applies on the date: it has no from-date, or its from-date is on or before it. */
    public boolean appliesOn(LocalDate date) {
        return from == null || !from.isAfter(date);
    }

    public Long getForwardAfter() {
        return forwardAfter;
    }

    public void setForwardAfter(Long forwardAfter) {
        this.forwardAfter = forwardAfter;
    }

    /** Whether this rate may apply to the claim (null: any claim, as the rates panel shows them). */
    public boolean appliesTo(Long claimId) {
        return appliesTo(forwardAfter, claimId);
    }

    /** Whether a rate forward-only after {@code forwardAfter} (null: not) may apply to the claim (null: any). */
    public static boolean appliesTo(Long forwardAfter, Long claimId) {
        return forwardAfter == null || claimId == null || claimId > forwardAfter;
    }
}
