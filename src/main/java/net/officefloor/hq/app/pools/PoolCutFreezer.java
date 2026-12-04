package net.officefloor.hq.app.pools;

import java.math.BigDecimal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fixes every pool member's cut for a period as it stands now (when the period is closed or
 * soft-closed), and makes it live again (when the period is reopened).
 */
@Service
public class PoolCutFreezer {

    private final PoolService pools;
    private final PoolPeriodCutRepository cuts;

    public PoolCutFreezer(PoolService pools, PoolPeriodCutRepository cuts) {
        this.pools = pools;
        this.cuts = cuts;
    }

    /** Fix each member's cut now for the period, replacing any fixed before. */
    @Transactional
    public void freeze(String sheetId, Long periodId) {
        cuts.deleteByPeriod(periodId);
        cuts.flush();
        for (PoolView pool : pools.views(sheetId)) {
            for (PoolView.Member m : pool.members()) {
                cuts.save(new PoolPeriodCut(sheetId, periodId, pool.crew(), pool.id(), m.personId(), m.poolId(),
                        m.cut() == null ? null : new BigDecimal(m.cut())));
            }
        }
        cuts.flush();
    }

    /** The period's cuts are live again. */
    @Transactional
    public void release(Long periodId) {
        cuts.deleteByPeriod(periodId);
    }
}
