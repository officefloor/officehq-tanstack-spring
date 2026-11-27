package net.officefloor.hq.app.period;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/**
 * A pool member's cut for a closed (or soft-closed) period, fixed when the period was closed: the member is a
 * person (personId) or another pool (memberPool, its name) of the pool; the cut is null when it had none.
 */
@Entity
@Table(name = "period_pool_cut")
public class PeriodPoolCut {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "pool_id", nullable = false)
    private Long poolId;

    @Column(name = "person_id")
    private Long personId;

    @Column(name = "member_pool")
    private String memberPool;

    @Column(name = "cut")
    private BigDecimal cut;

    protected PeriodPoolCut() {
    }

    public PeriodPoolCut(Long periodId, Long poolId, Long personId, String memberPool, BigDecimal cut) {
        this.periodId = periodId;
        this.poolId = poolId;
        this.personId = personId;
        this.memberPool = memberPool;
        this.cut = cut;
    }

    public Long getPeriodId() {
        return periodId;
    }

    /** The member's key as the screen matches it: {@code <poolId>:<personId>} or {@code <poolId>:pool:<name>}. */
    public String key() {
        return poolId + ":" + (memberPool != null ? "pool:" + memberPool : String.valueOf(personId));
    }

    public BigDecimal getCut() {
        return cut;
    }
}
