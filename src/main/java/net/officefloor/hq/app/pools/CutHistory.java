package net.officefloor.hq.app.pools;

import jakarta.persistence.EntityManager;
import java.sql.Savepoint;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.asof.AsOfReads;
import net.officefloor.hq.app.asof.SheetHistory;
import net.officefloor.hq.app.periods.Period;
import net.officefloor.hq.app.periods.PeriodRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The sheet's pools with each member's cut history: for every closed or soft-closed period, the member's cut fixed
 * when it closed (none for a member not in the pool then); for every other period whose to-date is on or before the
 * sheet's today, the member's cut as it stood at the end of that period — the pool, its members, the pot and the holds as they were
 * then (see {@link SheetHistory}), with that day as the sheet's today — none when there was none.
 *
 * <p>Each past period is worked out inside one transaction that is rolled back: the sheet as it stood then is put in
 * place of its live rows under a savepoint, the pools are read, and the savepoint is rolled back before the next.
 * Nothing is kept and nothing is audited.
 */
@Service
public class CutHistory {

    private final PoolService pools;
    private final PeriodRepository periods;
    private final SheetService sheets;
    private final SheetHistory history;
    private final AsOfReads asOfReads;
    private final JdbcTemplate jdbc;
    private final EntityManager entityManager;
    private final TransactionTemplate transactions;
    private final FrozenCuts frozen;

    public CutHistory(PoolService pools, PeriodRepository periods, SheetService sheets, SheetHistory history,
                      AsOfReads asOfReads, JdbcTemplate jdbc, EntityManager entityManager,
                      PlatformTransactionManager transactionManager, FrozenCuts frozen) {
        this.frozen = frozen;
        this.pools = pools;
        this.periods = periods;
        this.sheets = sheets;
        this.history = history;
        this.asOfReads = asOfReads;
        this.jdbc = jdbc;
        this.entityManager = entityManager;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** The sheet's pools as {@link PoolService#list} gives them, each member with its cut at the end of every period
     *  (by from-date) whose to-date is on or before the sheet's today. */
    public List<PoolService.PoolView> list(String sheetId) {
        return asOfReads.holding(sheetId, () -> transactions.execute(status -> {
            status.setRollbackOnly();
            List<PoolService.PoolView> now = pools.list(sheetId);
            if (now.isEmpty()) return now;
            LocalDate today = sheets.today(sheetId);
            List<Period> past = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                    .filter(p -> p.isFixed() || !p.getTo().isAfter(today)).toList();
            if (past.isEmpty()) return now;
            // pool name -> member key -> period name -> cut
            Map<String, Map<String, Map<String, String>>> then = new HashMap<>();
            Map<LocalDate, Map<String, Map<String, String>>> byDay = new HashMap<>();
            for (Period p : past) {
                // a closed or soft-closed period: the cuts fixed when it closed
                Map<String, Map<String, String>> cuts = p.isFixed() ? frozen.of(p.getId())
                        : byDay.computeIfAbsent(p.getTo(), day -> cutsAt(sheetId, day));
                cuts.forEach((pool, members) -> members.forEach((key, cut) -> then
                        .computeIfAbsent(pool, k -> new HashMap<>())
                        .computeIfAbsent(key, k -> new LinkedHashMap<>())
                        .put(p.getName(), cut)));
            }
            List<PoolService.PoolView> out = new ArrayList<>();
            for (PoolService.PoolView pool : now) {
                List<PoolService.MemberView> members = new ArrayList<>();
                for (PoolService.MemberView m : pool.members()) {
                    Map<String, String> mine = then.getOrDefault(pool.name(), Map.of()).getOrDefault(m.key(), Map.of());
                    List<PoolService.PeriodCut> cuts = new ArrayList<>();
                    for (Period p : past) cuts.add(new PoolService.PeriodCut(p.getName(), mine.get(p.getName())));
                    members.add(m.withHistory(cuts));
                }
                out.add(new PoolService.PoolView(pool.id(), pool.name(), members, pool.totalShare(), pool.balanced(),
                        pool.crew()));
            }
            return out;
        }));
    }

    /** Each pool's members' cuts (pool name -> member key -> cut, null: none) with the sheet as it stood at the end of
     *  {@code day}; the live rows are put back afterwards. */
    private Map<String, Map<String, String>> cutsAt(String sheetId, LocalDate day) {
        entityManager.flush();
        entityManager.clear();
        Savepoint savepoint = jdbc.execute((ConnectionCallback<Savepoint>) c -> c.setSavepoint());
        try {
            history.show(sheetId, day);
            Map<String, Map<String, String>> out = new HashMap<>();
            for (PoolService.PoolView pool : pools.list(sheetId)) {
                Map<String, String> cuts = new HashMap<>();
                for (PoolService.MemberView m : pool.members()) cuts.put(m.key(), m.cut());
                out.put(pool.name(), cuts);
            }
            return out;
        } finally {
            entityManager.clear();
            jdbc.execute((ConnectionCallback<Void>) c -> {
                c.rollback(savepoint);
                c.releaseSavepoint(savepoint);
                return null;
            });
        }
    }
}
