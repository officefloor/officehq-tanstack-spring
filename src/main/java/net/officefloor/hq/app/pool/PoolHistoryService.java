package net.officefloor.hq.app.pool;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import net.officefloor.hq.app.history.SheetHistory;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The sheet's pools with each member's cut history: for every period (by from-date) that is closed
 * or soft-closed, the member's cut as it was fixed when the period closed (whenever that was); for
 * every other period whose to-date is on or before the sheet's today, the member's cut as it stood at
 * the end of that period — the pools, their members, the pot and the holds as they were then (see
 * {@link SheetHistory}), with that day as the sheet's today. Null when there was none (the member,
 * its pool or a cut did not exist then). The history is worked out in a transaction that is then
 * rolled back: nothing is stored and nothing audited.
 */
@Service
public class PoolHistoryService {

    private final PoolService pools;
    private final PeriodRepository periods;
    private final SheetRepository sheetRows;
    private final SheetHistory history;
    private final TransactionTemplate rolledBack;

    @PersistenceContext
    private EntityManager entityManager;

    public PoolHistoryService(PoolService pools, PeriodRepository periods, SheetRepository sheetRows,
            SheetHistory history, PlatformTransactionManager transactions) {
        this.pools = pools;
        this.periods = periods;
        this.sheetRows = sheetRows;
        this.history = history;
        this.rolledBack = new TransactionTemplate(transactions);
        this.rolledBack.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** The sheet's pools (as {@link PoolService#list}), each member with its cut history. */
    public List<PoolService.PoolSummary> list(String sheetId, String user) {
        List<PoolService.PoolSummary> now = pools.list(sheetId, user);
        if (now.isEmpty()) {
            return now;
        }
        ReentrantLock lock = history.lockFor(sheetId);
        lock.lock();
        try {
            Map<String, Map<String, String>> cuts;
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                // Already inside a transaction that is rolled back (the as-of view): work in it, then
                // put the sheet back as of its (as-of) today.
                cuts = cutsAtPeriodEnds(sheetId, true);
            } else {
                cuts = rolledBack.execute(status -> {
                    status.setRollbackOnly();
                    return cutsAtPeriodEnds(sheetId, false);
                });
            }
            return withHistory(now, cuts);
        } finally {
            lock.unlock();
        }
    }

    /**
     * By period name (in from-date order), each member's cut (by {@link #key}) at the end of the
     * period. Rewrites the sheet's rows within the current transaction, which must be rolled back.
     */
    private Map<String, Map<String, String>> cutsAtPeriodEnds(String sheetId, boolean putBack) {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        Sheet sheet = sheetRows.findById(sheetId).orElse(null);
        if (sheet == null || sheet.getToday() == null) {
            return out;
        }
        LocalDate today = sheet.getToday();
        List<Period> shown = periods.findBySheetIdOrderByFromAscIdAsc(sheetId).stream()
                .filter(p -> p.isClosed() || (p.getTo() != null && !p.getTo().isAfter(today))).toList();
        if (shown.isEmpty()) {
            return out;
        }
        // A closed (or soft-closed) period shows the cuts fixed when it closed; read before the
        // sheet's rows are put back.
        Map<Long, Map<String, String>> fixed = new HashMap<>();
        for (Period p : shown) {
            if (p.isClosed()) {
                Map<String, String> cuts = new HashMap<>();
                p.getClosedPoolCuts().forEach((k, v) -> cuts.put(k, v.setScale(2, java.math.RoundingMode.HALF_EVEN)
                        .toPlainString()));
                fixed.put(p.getId(), cuts);
            }
        }
        // Latest date first: putting the sheet back to a date removes the people added after it, and
        // with them (by cascade) rows not journalled, such as their crews; an earlier date needs none of those.
        Map<LocalDate, Map<String, String>> byDate = new HashMap<>();
        List<LocalDate> dates = shown.stream().filter(p -> !p.isClosed()).map(Period::getTo).distinct()
                .sorted(java.util.Comparator.reverseOrder()).toList();
        for (LocalDate date : dates) {
            byDate.put(date, cutsAsOf(sheetId, date));
        }
        for (Period p : shown) {
            out.put(p.getName(), p.isClosed() ? fixed.get(p.getId()) : byDate.get(p.getTo()));
        }
        if (putBack && !dates.isEmpty()) {
            entityManager.flush();
            history.restore(sheetId, today);
            entityManager.clear();
        }
        return out;
    }

    /** Each member's cut (by {@link #key}) with the sheet put back as it stood at the end of the date. */
    private Map<String, String> cutsAsOf(String sheetId, LocalDate date) {
        entityManager.flush();
        history.restore(sheetId, date);
        entityManager.clear();
        Map<String, String> cuts = new HashMap<>();
        Sheet then = sheetRows.findById(sheetId).orElse(null);
        if (then == null) {
            return cuts;
        }
        for (PoolService.PoolSummary pool : pools.summaries(then)) {
            for (PoolService.MemberSummary m : pool.members()) {
                if (m.cut() != null) {
                    cuts.put(key(pool, m), m.cut());
                }
            }
        }
        return cuts;
    }

    private static List<PoolService.PoolSummary> withHistory(List<PoolService.PoolSummary> now,
            Map<String, Map<String, String>> cuts) {
        if (cuts == null || cuts.isEmpty()) {
            return now;
        }
        List<PoolService.PoolSummary> out = new ArrayList<>(now.size());
        for (PoolService.PoolSummary pool : now) {
            List<PoolService.MemberSummary> members = new ArrayList<>(pool.members().size());
            for (PoolService.MemberSummary m : pool.members()) {
                String key = key(pool, m);
                List<PoolService.PeriodCut> line = new ArrayList<>();
                cuts.forEach((period, byMember) -> line.add(new PoolService.PeriodCut(period, byMember.get(key))));
                members.add(m.withHistory(line));
            }
            out.add(new PoolService.PoolSummary(pool.id(), pool.name(), members, pool.totalShare(), pool.balanced(),
                    pool.crew()));
        }
        return out;
    }

    /** A member's line: its pool (or crew) and the person or pool it is. */
    private static String key(PoolService.PoolSummary pool, PoolService.MemberSummary m) {
        return PoolService.memberKey(pool, m);
    }
}
