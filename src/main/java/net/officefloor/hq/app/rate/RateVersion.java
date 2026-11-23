package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** An older version of a rate: the value (and to-date) a later setting for the same grade and
 *  from-date replaced. The rate in force is always the newest, held on the {@link Rate} itself. */
@Entity
@Table(name = "rate_version")
public class RateVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rate_id", nullable = false)
    private Long rateId;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "rate", nullable = false, precision = 7, scale = 2)
    private BigDecimal rate;

    @Column(name = "to_date")
    private LocalDate toDate;

    /** When this version was saved forward-only (see {@link Rate#getForwardAfter()}); null when
     *  it applied to every claim. */
    @Column(name = "forward_after")
    private Long forwardAfter;

    protected RateVersion() {
    }

    public RateVersion(Long rateId, int version, BigDecimal rate, LocalDate toDate, Long forwardAfter) {
        this(rateId, version, rate, toDate);
        this.forwardAfter = forwardAfter;
    }

    public RateVersion(Long rateId, int version, BigDecimal rate, LocalDate toDate) {
        this.rateId = rateId;
        this.version = version;
        this.rate = rate;
        this.toDate = toDate;
    }

    public Long getId() {
        return id;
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

    public LocalDate getToDate() {
        return toDate;
    }

    public Long getForwardAfter() {
        return forwardAfter;
    }
}
