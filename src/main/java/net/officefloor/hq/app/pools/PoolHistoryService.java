package net.officefloor.hq.app.pools;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.asof.AsOfFilter;
import net.officefloor.hq.app.asof.AsOfService;
import net.officefloor.hq.app.periods.Period;
import net.officefloor.hq.app.periods.PeriodRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The sheet's pools with their cut history: for every period whose to-date is on or before the
 * sheet's today, each member's cut as it stood at the end of that period — the pool, its members,
 * the pot and the holds as they were then, with that day as the sheet's today ({@link AsOfService})
 * — null when there was none (the pool or the member not there then, or no cut).
 * <p>
 * A closed or soft-closed period instead shows each member's cut fixed when it was closed
 * ({@link PoolCutFreezer}), whenever that was and whatever its to-date (null for a member not in
 * the pool then, or with no cut then); reopening it makes it live again.
 * <p>
 * The sheet as of each such day is put back on a transaction that is always rolled back, so the
 * store, the audit file and every other user are unaffected.
 */
@Service
public class PoolHistoryService {

    private final PoolService pools;
    private final PoolPeriodCutRepository fixedCuts;
    private final PeriodRepository periods;
    private final SheetService sheets;
    private final AsOfService asOf;
    private final EntityManager entityManager;
    private final TransactionTemplate transactions;

    public PoolHistoryService(PoolService pools, PoolPeriodCutRepository fixedCuts, PeriodRepository periods, SheetService sheets, AsOfService asOf,
            EntityManager entityManager, PlatformTransactionManager transactionManager) {
        this.pools = pools;
        this.fixedCuts = fixedCuts;
        this.periods = periods;
        this.sheets = sheets;
        this.asOf = asOf;
        this.entityManager = entityManager;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** A member's place: the pool (or crew) it is in and the person or pool it is. */
    private record Key(boolean crew, Long pool, Long person, Long memberPool) {

        static Key of(PoolView pool, PoolView.Member m) {
            return new Key(pool.crew(), pool.id(), m.personId(), m.poolId());
        }
    }

    /** The pools as {@link PoolService#views} has them, each member with its cut at each ended period's end. */
    public List<PoolView> views(String sheetId) {
        List<PoolView> now = pools.views(sheetId);
        LocalDate today = sheets.today(sheetId);
        List<Period> ended = new ArrayList<>();
        for (Period p : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            if (!p.getTo().isAfter(today) || p.isFixed()) {
                ended.add(p);
            }
        }
        if (ended.isEmpty()) {
            return now;
        }
        // the cuts fixed when each closed or soft-closed period was closed
        Map<Long, Map<Key, String>> fixedOf = new HashMap<>();
        for (Period p : ended) {
            if (p.isFixed()) {
                fixedOf.put(p.getId(), new HashMap<>());
            }
        }
        for (PoolPeriodCut c : fixedCuts.findBySheetId(sheetId)) {
            Map<Key, String> cuts = fixedOf.get(c.getPeriodId());
            if (cuts != null) {
                cuts.put(new Key(c.isCrew(), c.getPoolId(), c.getPersonId(), c.getMemberPoolId()),
                        c.getCut() == null ? null : c.getCut().setScale(2).toPlainString());
            }
        }
        // the cuts at the end of each day that ends a period (once per day), worked out on a
        // rolled-back transaction (the as-of read's own, when this is one)
        Map<LocalDate, Map<Key, String>> cutsOn = new LinkedHashMap<>();
        List<LocalDate> days = new ArrayList<>();
        for (Period p : ended) {
            if (p.isFixed()) {
                continue;
            }
            if (!cutsOn.containsKey(p.getTo())) {
                cutsOn.put(p.getTo(), Map.of());
                if (asOf.hasStateOn(sheetId, p.getTo())) {
                    days.add(p.getTo());
                }
            }
        }
        if (!days.isEmpty()) {
            boolean inAsOfRead = TransactionSynchronizationManager.isActualTransactionActive();
            LocalDate shownDay = AsOfFilter.currentDay();
            transactions.executeWithoutResult(tx -> {
                tx.setRollbackOnly();
                entityManager.flush();
                for (LocalDate day : days) {
                    asOf.putBack(sheetId, day);
                    entityManager.clear();
                    Map<Key, String> cuts = new HashMap<>();
                    for (PoolView pool : pools.views(sheetId)) {
                        for (PoolView.Member m : pool.members()) {
                            cuts.put(Key.of(pool, m), m.cut());
                        }
                    }
                    cutsOn.put(day, cuts);
                }
                if (inAsOfRead && shownDay != null) {
                    // the rest of the as-of read sees the sheet as of its own day again
                    asOf.putBack(sheetId, shownDay);
                    entityManager.clear();
                }
            });
        }
        List<PoolView> out = new ArrayList<>();
        for (PoolView pool : now) {
            List<PoolView.Member> members = new ArrayList<>();
            for (PoolView.Member m : pool.members()) {
                Key key = Key.of(pool, m);
                List<PoolView.PeriodCut> history = new ArrayList<>();
                for (Period p : ended) {
                    Map<Key, String> cuts = p.isFixed() ? fixedOf.get(p.getId()) : cutsOn.get(p.getTo());
                    history.add(new PoolView.PeriodCut(p.getName(), cuts.get(key)));
                }
                members.add(m.withPeriodCuts(history));
            }
            out.add(new PoolView(pool.id(), pool.name(), members, pool.totalShare(), pool.balanced(), pool.crew()));
        }
        return out;
    }
}
