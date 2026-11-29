package net.officefloor.hq.app.rates;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** An older version of a rate: the value (and to-date) a later setting of the same grade and from-date replaced. */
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

    protected RateVersion() {}

    /** The version {@code r} holds now, kept as it is replaced. */
    public static RateVersion of(Rate r) {
        RateVersion v = new RateVersion();
        v.rateId = r.getId();
        v.version = r.getVersion();
        v.rate = r.getRate();
        v.toDate = r.getTo();
        return v;
    }

    public Long getId() { return id; }
    public Long getRateId() { return rateId; }
    public int getVersion() { return version; }
    public BigDecimal getRate() { return rate; }
    public LocalDate getTo() { return toDate; }
}
