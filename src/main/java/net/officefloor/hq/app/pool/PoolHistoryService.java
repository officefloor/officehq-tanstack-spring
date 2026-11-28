package net.officefloor.hq.app.pool;

import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.history.AsOfContext;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.sheet.Settings;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each pool member's cut as it stood at the end of each period whose to-date is on or before the
 * sheet's today: the pools, their members, the pot and the holds as they were at the end of that day
 * (see {@link HistoryService#pastAsOf}), with that day as the sheet's today, worked out as
 * {@link PoolService#list(PoolService.Rows)} works out the pools now. A day the sheet's today has not
 * yet passed is the sheet as it stands. A closed or soft-closed period instead shows the cuts fixed
 * when it was closed (whatever its to-date), until it is reopened. Nothing is stored or audited.
 */
@Service
public class PoolHistoryService {

    /** A period shown in the cut history: its name, and the cuts then by pool and member (see {@link #key}). */
    public record PeriodCuts(String period, Map<String, String> cuts) {

        /** A member's cut at the end of the period; null when there was none. */
        public String cut(PoolService.PoolState pool, PoolService.Member member) {
            return cuts.get(key(pool, member));
        }
    }

    /** Stored rows are read into entities by their fields, as the store holds them. */
    private static final JsonMapper JSON = JsonMapper.builder()
            .changeDefaultVisibility(v -> v.withVisibility(PropertyAccessor.ALL, Visibility.NONE)
                    .withVisibility(PropertyAccessor.FIELD, Visibility.ANY))
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    private static final TypeReference<Map<String, List<Map<String, String>>>> DUMP = new TypeReference<>() {
    };

    private final PoolService pools;
    private final PeriodRepository periods;
    private final SheetRepository sheets;
    private final HistoryService history;
    private final TransactionTemplate committed;

    public PoolHistoryService(PoolService pools, PeriodRepository periods, SheetRepository sheets,
            HistoryService history, PlatformTransactionManager transactions) {
        this.pools = pools;
        this.periods = periods;
        this.sheets = sheets;
        this.history = history;
        this.committed = new TransactionTemplate(transactions);
        this.committed.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.committed.setReadOnly(true);
    }

    /** A member's key within the sheet's pools: the pool (a crew's marked), then the person or member pool. */
    static String key(PoolService.PoolState pool, PoolService.Member member) {
        return (pool.crew() != null ? "crew-" : "pool-") + pool.id() + "/"
                + (member.person() != null ? "person-" + member.person().getId() : "pool-" + member.pool().getId());
    }

    /**
     * For every period of the sheet whose to-date is on or before its today (earliest first), each
     * member's cut at the end of that period.
     */
    @Transactional(readOnly = true)
    public List<PeriodCuts> history(String sheetId) {
        Optional<Sheet> sheet = sheets.findById(sheetId);
        if (sheet.isEmpty()) {
            return List.of();
        }
        LocalDate today = sheet.get().getToday();
        // the sheet's today as stored: an as-of view has its own today in place for this request
        LocalDate stored = AsOfContext.current().isEmpty() ? today
                : committed.execute(s -> sheets.findById(sheetId).map(Sheet::getToday).orElse(today));
        List<PeriodCuts> out = new ArrayList<>();
        for (Period p : periods.findBySheetIdOrderByFromDateAsc(sheetId)) {
            if (p.isClosed() && p.isCutsFixed()) {
                // fixed when the period was closed or soft-closed: shown as it stood then
                Map<String, String> fixed = new HashMap<>();
                p.getPoolCuts().forEach((k, v) -> fixed.put(k, v.setScale(2).toPlainString()));
                out.add(new PeriodCuts(p.getName(), fixed));
                continue;
            }
            LocalDate end = p.getToDate();
            if (end.isAfter(today)) {
                continue;
            }
            PoolService.Rows rows = !end.isBefore(stored) ? pools.rows(sheetId, end) : past(sheetId, end);
            Map<String, String> cuts = new HashMap<>();
            for (PoolService.PoolState s : PoolService.list(rows)) {
                for (PoolService.Member m : s.members()) {
                    if (m.cut() != null) {
                        cuts.put(key(s, m), m.cut().toPlainString());
                    }
                }
            }
            out.add(new PeriodCuts(p.getName(), cuts));
        }
        return out;
    }

    /** Each pool member's cut as it stands now, by member key (a member with no cut left out). */
    @Transactional(readOnly = true)
    public Map<String, java.math.BigDecimal> cutsNow(String sheetId) {
        Map<String, java.math.BigDecimal> cuts = new LinkedHashMap<>();
        for (PoolService.PoolState s : pools.list(sheetId)) {
            for (PoolService.Member m : s.members()) {
                if (m.cut() != null) {
                    cuts.put(key(s, m), m.cut());
                }
            }
        }
        return cuts;
    }

    /** The sheet's rows as they stood at the end of a day before its today (none then: an empty sheet). */
    private PoolService.Rows past(String sheetId, LocalDate day) {
        Optional<HistoryService.Past> found = history.pastAsOf(sheetId, day);
        if (found.isEmpty()) {
            return new PoolService.Rows(List.of(), List.of(), List.of(), List.of(), List.of(), null, day);
        }
        HistoryService.State state = found.get().state();
        Map<String, List<Map<String, String>>> tables = found.get().tables() == null ? Map.of()
                : JSON.readValue(found.get().tables(), DUMP);
        return new PoolService.Rows(state.people(),
                rows(tables, "pool", Pool.class), rows(tables, "pool_member", PoolMember.class),
                rows(tables, "crew", Crew.class), rows(tables, "crew_member", CrewMember.class),
                new Settings(state.settings()).pot(), day);
    }

    /** A table's stored rows as entities, in the order they were added (by id). */
    private static <T> List<T> rows(Map<String, List<Map<String, String>>> tables, String table, Class<T> type) {
        List<Map<String, String>> rows = new ArrayList<>(tables.getOrDefault(table, List.of()));
        rows.sort(Comparator.comparingLong(r -> Long.parseLong(upper(r).get("ID"))));
        List<T> out = new ArrayList<>();
        for (Map<String, String> row : rows) {
            Map<String, String> fields = new LinkedHashMap<>();
            row.forEach((column, value) -> fields.put(field(column), value));
            out.add(JSON.convertValue(fields, type));
        }
        return out;
    }

    private static Map<String, String> upper(Map<String, String> row) {
        Map<String, String> r = new HashMap<>();
        row.forEach((k, v) -> r.put(k.toUpperCase(), v));
        return r;
    }

    /** A column's field: SHARE_ID to shareId. */
    private static String field(String column) {
        StringBuilder b = new StringBuilder();
        boolean up = false;
        for (char c : column.toLowerCase().toCharArray()) {
            if (c == '_') {
                up = true;
            } else {
                b.append(up ? Character.toUpperCase(c) : c);
                up = false;
            }
        }
        return b.toString();
    }
}
