package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** An older version of a rate: a value it held before a newer one replaced it. */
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

    @Column(name = "pct", nullable = false, precision = 9, scale = 2)
    private BigDecimal pct;

    @Column(name = "to_date")
    private LocalDate toDate;

    protected RateVersion() {
    }

    /** The version a rate holds now, kept as it is replaced. */
    public static RateVersion of(Rate rate) {
        return new RateVersion(rate.getSheetId(), rate.getId(), rate.getVersion(), rate.getPct(), rate.getToDate());
    }

    public RateVersion(String sheetId, Long rateId, int version, BigDecimal pct, LocalDate toDate) {
        this.sheetId = sheetId;
        this.rateId = rateId;
        this.version = version;
        this.pct = pct;
        this.toDate = toDate;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getRateId() {
        return rateId;
    }

    public int getVersion() {
        return version;
    }

    public BigDecimal getPct() {
        return pct;
    }

    public LocalDate getToDate() {
        return toDate;
    }
}
