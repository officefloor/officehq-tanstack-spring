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
 * One version of a rate (a grade and from-date on a sheet): its percent and to-date as that
 * version set them. Versions count from 1; the newest is the one in force.
 */
@Entity
@Table(name = "rate_version")
public class RateVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "rate_id", nullable = false)
    private Long rateId;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "rate", nullable = false, precision = 7, scale = 2)
    private BigDecimal rate;

    @Column(name = "to_date")
    private LocalDate to;

    protected RateVersion() {
    }

    public RateVersion(Rate rate) {
        this.sheetId = rate.getSheetId();
        this.rateId = rate.getId();
        this.version = rate.getVersions();
        this.rate = rate.getRate();
        this.to = rate.getTo();
    }

    public Long getRateId() {
        return rateId;
    }

    public int getVersion() {
        return version;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public LocalDate getTo() {
        return to;
    }
}
