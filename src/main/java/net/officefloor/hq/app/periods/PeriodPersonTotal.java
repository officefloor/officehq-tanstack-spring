package net.officefloor.hq.app.periods;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** A person's due-total and carried figure for a closed or soft-closed period, fixed when it was closed. */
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

    @Column(name = "total", nullable = false, precision = 17, scale = 2)
    private BigDecimal total;

    /** Null for figures fixed before carried figures were kept. */
    @Column(name = "carried", precision = 17, scale = 2)
    private BigDecimal carried;

    protected PeriodPersonTotal() {
    }

    public PeriodPersonTotal(Long periodId, Long personId, BigDecimal total, BigDecimal carried) {
        this.periodId = periodId;
        this.personId = personId;
        this.total = total;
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
