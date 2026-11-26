package net.officefloor.hq.app.period;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** A person's due-total for a closed period, fixed when the period was closed. */
@Entity
@Table(name = "period_person_total")
public class PeriodPersonTotal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "total", nullable = false)
    private BigDecimal total;

    /** The person's carried figure for the period, fixed when it was closed. */
    @Column(name = "carried", nullable = false)
    private BigDecimal carried = BigDecimal.ZERO.setScale(2);

    protected PeriodPersonTotal() {
    }

    public PeriodPersonTotal(Long periodId, Long personId, BigDecimal total) {
        this.periodId = periodId;
        this.personId = personId;
        this.total = total;
    }

    public PeriodPersonTotal(Long periodId, Long personId, BigDecimal total, BigDecimal carried) {
        this(periodId, personId, total);
        this.carried = carried;
    }

    public BigDecimal getCarried() {
        return carried;
    }

    public Long getPeriodId() {
        return periodId;
    }

    public Long getPersonId() {
        return personId;
    }

    public BigDecimal getTotal() {
        return total;
    }
}
