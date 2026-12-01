package net.officefloor.hq.app.period;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/** A pool member's cut, fixed when its period was closed or soft-closed: the pool by name, the member by
 *  its key within the pool (its person id, or 'pool-' and the name of the pool it is), and the cut. */
@Embeddable
public class PeriodPoolCut {

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "pool_name", nullable = false)
    private String poolName;

    @Column(name = "member_key", nullable = false)
    private String memberKey;

    @Column(nullable = false)
    private BigDecimal cut;

    protected PeriodPoolCut() {
    }

    public PeriodPoolCut(String sheetId, String poolName, String memberKey, BigDecimal cut) {
        this.sheetId = sheetId;
        this.poolName = poolName;
        this.memberKey = memberKey;
        this.cut = cut.setScale(2);
    }

    public String getPoolName() {
        return poolName;
    }

    public String getMemberKey() {
        return memberKey;
    }

    public BigDecimal getCut() {
        return cut;
    }
}
