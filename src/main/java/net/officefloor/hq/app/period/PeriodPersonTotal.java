package net.officefloor.hq.app.period;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** A person's due-total for a period, fixed when the period was closed. */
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

    protected PeriodPersonTotal() {
    }

    public PeriodPersonTotal(Long periodId, Long personId, BigDecimal total) {
        this.periodId = periodId;
        this.personId = personId;
        this.total = total;
    }

    public Long getPeriodId() {
        return periodId;
    }

    public Long getPersonId() {
        return personId;
    }

    /** Adds to the total. */
    public void add(BigDecimal more) {
        this.total = total.add(more);
    }

    public BigDecimal getTotal() {
        return total;
    }
}
