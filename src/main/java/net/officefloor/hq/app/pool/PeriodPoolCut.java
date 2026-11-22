package net.officefloor.hq.app.pool;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A pool member's cut for a period, fixed when the period was closed or soft-closed: the cut as the
 * pool showed it at that moment (blank: none). The member is keyed by its pool's name and its own key
 * (see {@link PoolService#memberKey}).
 */
@Entity
@Table(name = "period_pool_cut")
public class PeriodPoolCut {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "pool_name", nullable = false)
    private String poolName;

    @Column(name = "member_key", nullable = false)
    private String memberKey;

    @Column(name = "cut", nullable = false)
    private String cut;

    protected PeriodPoolCut() {
    }

    public PeriodPoolCut(String sheetId, Long periodId, String poolName, String memberKey, String cut) {
        this.sheetId = sheetId;
        this.periodId = periodId;
        this.poolName = poolName;
        this.memberKey = memberKey;
        this.cut = cut;
    }

    public Long getPeriodId() {
        return periodId;
    }

    public String getPoolName() {
        return poolName;
    }

    public String getMemberKey() {
        return memberKey;
    }

    public String getCut() {
        return cut;
    }
}
