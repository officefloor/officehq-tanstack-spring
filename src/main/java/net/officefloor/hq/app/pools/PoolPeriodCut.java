package net.officefloor.hq.app.pools;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/**
 * A pool member's cut for a closed or soft-closed period, fixed as it stood when the period was
 * closed: the pool (or crew) it is in, the person or pool it is, and the cut (null: none).
 */
@Entity
@Table(name = "pool_period_cut")
public class PoolPeriodCut {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "crew", nullable = false)
    private boolean crew;

    @Column(name = "pool_id", nullable = false)
    private Long poolId;

    @Column(name = "person_id")
    private Long personId;

    @Column(name = "member_pool_id")
    private Long memberPoolId;

    @Column(name = "cut", precision = 17, scale = 2)
    private BigDecimal cut;

    protected PoolPeriodCut() {
    }

    public PoolPeriodCut(String sheetId, Long periodId, boolean crew, Long poolId, Long personId,
            Long memberPoolId, BigDecimal cut) {
        this.sheetId = sheetId;
        this.periodId = periodId;
        this.crew = crew;
        this.poolId = poolId;
        this.personId = personId;
        this.memberPoolId = memberPoolId;
        this.cut = cut;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getPeriodId() {
        return periodId;
    }

    public boolean isCrew() {
        return crew;
    }

    public Long getPoolId() {
        return poolId;
    }

    public Long getPersonId() {
        return personId;
    }

    public Long getMemberPoolId() {
        return memberPoolId;
    }

    public BigDecimal getCut() {
        return cut;
    }
}
