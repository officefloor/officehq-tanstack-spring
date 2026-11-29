package net.officefloor.hq.app.pools;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Each pool member's cut fixed when a period was closed or soft-closed: the cuts as {@link PoolService#list} gives
 * them at that moment. Reopening the period clears them, so its cuts are live again.
 */
@Service
public class FrozenCuts {

    private final PoolService pools;
    private final JdbcTemplate jdbc;

    public FrozenCuts(PoolService pools, JdbcTemplate jdbc) {
        this.pools = pools;
        this.jdbc = jdbc;
    }

    /** Fix every pool member's cut for the period as it stands now (replacing any fixed before). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void freeze(String sheetId, long periodId) {
        clear(periodId);
        for (PoolService.PoolView pool : pools.list(sheetId)) {
            for (PoolService.MemberView m : pool.members()) {
                jdbc.update("merge into period_pool_cut (period_id, pool_name, member_key, cut) "
                                + "key (period_id, pool_name, member_key) values (?, ?, ?, ?)",
                        periodId, pool.name(), m.key(), m.cut() == null ? null : new BigDecimal(m.cut()));
            }
        }
    }

    /** Drop the period's fixed cuts: they are live again. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void clear(long periodId) {
        jdbc.update("delete from period_pool_cut where period_id = ?", periodId);
    }

    /** The period's fixed cuts: pool name -> member key -> cut (null: none then). */
    public Map<String, Map<String, String>> of(long periodId) {
        Map<String, Map<String, String>> out = new HashMap<>();
        jdbc.query("select pool_name, member_key, cut from period_pool_cut where period_id = ?", rs -> {
            BigDecimal cut = rs.getBigDecimal(3);
            out.computeIfAbsent(rs.getString(1), k -> new HashMap<>())
                    .put(rs.getString(2), cut == null ? null : cut.setScale(2).toPlainString());
        }, periodId);
        return out;
    }
}
