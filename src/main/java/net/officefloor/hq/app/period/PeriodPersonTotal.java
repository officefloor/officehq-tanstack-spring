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

    /** The person's carried figure for the period, fixed with the total; null: not fixed (live). */
    @Column(name = "carried")
    private BigDecimal carried;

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

    /** Adds to the carried figure (when either is fixed). */
    public void addCarried(BigDecimal more) {
        if (more != null) {
            this.carried = carried == null ? more : carried.add(more);
        }
    }

    public BigDecimal getCarried() {
        return carried;
    }

    public BigDecimal getTotal() {
        return total;
    }
}
