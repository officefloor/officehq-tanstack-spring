package net.officefloor.hq.app.export;

import net.officefloor.hq.app.pool.PoolService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The pools export: a header line {@code pool,member,share,cut}, then one line per member, pools in
 * the order added and members in the order added. A member pool is written {@code pool:<name>}; the
 * cut is as shown (empty when the pool shows none, or the member is out of its dates). Values are
 * quoted as in the people export; every line ends with a line feed.
 */
@Service
public class PoolsExportService {

    private final PoolService pools;

    public PoolsExportService(PoolService pools) {
        this.pools = pools;
    }

    @Transactional(readOnly = true)
    public String csv(String sheet) {
        StringBuilder out = new StringBuilder("pool,member,share,cut\n");
        for (PoolService.PoolView p : pools.list(sheet)) {
            for (PoolService.MemberView m : p.members()) {
                String member = m.pool() != null ? "pool:" + m.pool() : m.name();
                String cut = p.balanced() && m.current() && m.cut() != null ? m.cut() : "";
                out.append(PeopleExportService.field(p.name())).append(',')
                        .append(PeopleExportService.field(member)).append(',')
                        .append(PeopleExportService.field(m.share())).append(',')
                        .append(PeopleExportService.field(cut)).append('\n');
            }
        }
        return out.toString();
    }
}
