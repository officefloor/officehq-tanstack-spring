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
 * The sheet's pools with each member's cut as it stood at the end of every period whose to-date is on
 * or before the sheet's today: the pool, its members, the pot and the holds as they were then, with
 * that day as the sheet's today (each worked out over the sheet rebuilt so, then thrown away).
 */
@Service
public class PoolCutHistory {

    /** The pools as listed, and for each pool (by name), each member (by key) and period (by name, in
     *  from-date order), the member's cut then; null when there was none. */
    public record Listing(List<PoolService.Listed> pools, List<String> periods,
            Map<String, Map<String, Map<String, java.math.BigDecimal>>> cuts) {
    }

    private record Now(List<PoolService.Listed> pools, List<Period> ended) {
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
            List<String> names = now.ended().stream().map(Period::getName).toList();
            for (Period period : now.ended()) {
                List<PoolService.Listed> then = sheetAsOf.atEndOf(sheetId, period.getTo(),
                        rows -> pools.list(sheetId));
                for (PoolService.Listed pool : then) {
                    for (PoolService.Member m : pool.members()) {
                        if (m.cut() != null) {
                            cuts.computeIfAbsent(pool.name(), k -> new HashMap<>())
                                    .computeIfAbsent(key(m), k -> new LinkedHashMap<>())
                                    .put(period.getName(), m.cut());
                        }
                    }
                }
            }
            return new Listing(now.pools(), names, cuts);
        }
    }

    private Now now(String sheetId) {
        LocalDate today = sheets.today(sheetId);
        List<PoolService.Listed> listed = pools.list(sheetId);
        List<Period> ended = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> p.getTo() != null && !p.getTo().isAfter(today)).toList();
        return new Now(listed, ended);
    }
}
