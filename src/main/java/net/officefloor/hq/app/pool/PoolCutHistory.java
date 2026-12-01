package net.officefloor.hq.app.pool;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.history.SheetAsOf;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;

/**
 * The sheet's pools with each member's cut for every period whose to-date is on or before the sheet's
 * today, or that is closed or soft-closed. For a closed or soft-closed period, the cut fixed at the
 * moment it was closed; for an open one, as it stood at the end of the period: the pool, its members,
 * the pot and the holds as they were then, with that day as the sheet's today (each worked out over the
 * sheet rebuilt so, then thrown away).
 */
@Service
public class PoolCutHistory {

    /** The pools as listed, and for each pool (by name), each member (by key) and period (by name, in
     *  from-date order), the member's cut then; null when there was none. */
    public record Listing(List<PoolService.Listed> pools, List<String> periods,
            Map<String, Map<String, Map<String, java.math.BigDecimal>>> cuts) {
    }

    /** A period listed: its name and to-date, and, when it is closed or soft-closed, each member's cut fixed
     *  then (by pool name, then member key); null while open. */
    private record Shown(String name, LocalDate to,
            Map<String, Map<String, java.math.BigDecimal>> fixed) {
    }

    private record Now(List<PoolService.Listed> pools, List<Shown> ended) {
    }

    private final PoolService pools;
    private final PeriodRepository periods;
    private final SheetService sheets;
    private final SheetAsOf sheetAsOf;

    public PoolCutHistory(PoolService pools, PeriodRepository periods, SheetService sheets, SheetAsOf sheetAsOf) {
        this.pools = pools;
        this.periods = periods;
        this.sheets = sheets;
        this.sheetAsOf = sheetAsOf;
    }

    /** A member's key within its pool: its person id, or 'pool-' and the name of the pool it is. */
    public static String key(PoolService.Member m) {
        return m.personId() != null ? String.valueOf(m.personId()) : "pool-" + m.memberPool();
    }

    /** The sheet's pools now (or, given an as-of date, as they stood at its end) with their cut history. */
    public Listing list(String sheetId, LocalDate asOf) {
        synchronized (SheetAsOf.lockFor(sheetId)) {
            Now now = asOf == null ? now(sheetId) : sheetAsOf.atEndOf(sheetId, asOf, then -> now(sheetId));
            Map<String, Map<String, Map<String, java.math.BigDecimal>>> cuts = new HashMap<>();
            List<String> names = now.ended().stream().map(Shown::name).toList();
            for (Shown period : now.ended()) {
                if (period.fixed() != null) {
                    period.fixed().forEach((pool, members) -> members.forEach((key, cut) -> cuts
                            .computeIfAbsent(pool, k -> new HashMap<>())
                            .computeIfAbsent(key, k -> new LinkedHashMap<>())
                            .put(period.name(), cut)));
                    continue;
                }
                List<PoolService.Listed> then = sheetAsOf.atEndOf(sheetId, period.to(),
                        rows -> pools.list(sheetId));
                for (PoolService.Listed pool : then) {
                    for (PoolService.Member m : pool.members()) {
                        if (m.cut() != null) {
                            cuts.computeIfAbsent(pool.name(), k -> new HashMap<>())
                                    .computeIfAbsent(key(m), k -> new LinkedHashMap<>())
                                    .put(period.name(), m.cut());
                        }
                    }
                }
            }
            return new Listing(now.pools(), names, cuts);
        }
    }

    /** The period's cuts fixed when it was closed or soft-closed (by pool name, then member key); null while open. */
    private static Map<String, Map<String, java.math.BigDecimal>> fixed(Period period) {
        if (!period.isClosed() && !period.isSoftClosed()) {
            return null;
        }
        Map<String, Map<String, java.math.BigDecimal>> fixed = new HashMap<>();
        for (net.officefloor.hq.app.period.PeriodPoolCut cut : period.getClosedPoolCuts()) {
            fixed.computeIfAbsent(cut.getPoolName(), k -> new HashMap<>()).put(cut.getMemberKey(), cut.getCut());
        }
        return fixed;
    }

    private Now now(String sheetId) {
        LocalDate today = sheets.today(sheetId);
        List<PoolService.Listed> listed = pools.list(sheetId);
        List<Shown> ended = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> p.isClosed() || p.isSoftClosed() || p.getTo() != null && !p.getTo().isAfter(today))
                .map(p -> new Shown(p.getName(), p.getTo(), fixed(p))).toList();
        return new Now(listed, ended);
    }
}
