package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Each pool member's cut fixed for a period when it was closed or soft-closed. */
@Service
public class PoolCutFreezer {

    private final PoolService pools;
    private final JdbcTemplate jdbc;

    public PoolCutFreezer(PoolService pools, JdbcTemplate jdbc) {
        this.pools = pools;
        this.jdbc = jdbc;
    }

    /** Fixes, for the period, every pool member's cut as it stands now (a member with no cut: none). */
    @Transactional
    public void freeze(String sheetId, String user, long periodId) {
        clear(periodId);
        for (PoolService.PoolLine line : pools.list(sheetId, user)) {
            for (PoolService.MemberLine m : line.members()) {
                if (m.cut() != null) {
                    jdbc.update("INSERT INTO period_pool_cut (period_id, pool_id, member_id, cut) VALUES (?, ?, ?, ?)",
                            periodId, line.pool().getId(), m.member().getId(), m.cut());
                }
            }
        }
    }

    /** Makes the period's cuts live again. */
    @Transactional
    public void clear(long periodId) {
        jdbc.update("DELETE FROM period_pool_cut WHERE period_id = ?", periodId);
    }

    /** The cuts fixed for the period, by pool member. */
    static Map<PoolService.MemberKey, BigDecimal> load(JdbcTemplate jdbc, long periodId) {
        Map<PoolService.MemberKey, BigDecimal> out = new HashMap<>();
        jdbc.query("SELECT pool_id, member_id, cut FROM period_pool_cut WHERE period_id = ?",
                rs -> {
                    out.put(new PoolService.MemberKey(rs.getLong(1), rs.getLong(2)), rs.getBigDecimal(3).setScale(2));
                }, periodId);
        return out;
    }
}
