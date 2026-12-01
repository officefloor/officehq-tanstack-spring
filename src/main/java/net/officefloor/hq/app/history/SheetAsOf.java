package net.officefloor.hq.app.history;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * A sheet as it stood at the end of a date: the rows its figures are worked from (the sheet, its
 * people with their grades and holds, claims, rates, dated settings, pools and crews) as every change made while
 * the sheet's today was on or before that date left them — later changes not made — with that date as
 * the sheet's today. The work runs in a transaction of its own over those rows, which is then rolled
 * back: nothing it sees is ever kept. Every table kept under the sheet is rebuilt so; a person added
 * since is not on it.
 */
@Service
public class SheetAsOf {

    /** The sheet's rows at the end of the date: by table, then by row key, each row by column name. */
    public record Rows(Map<String, Map<String, Map<String, Object>>> tables) {

        /** Whether the person was on the sheet then. */
        public boolean hadPerson(Long personId) {
            return tables.getOrDefault("PERSON", Map.of()).values().stream()
                    .anyMatch(row -> personId.equals(((Number) row.get("ID")).longValue()));
        }

        /** Whether the claim was on the sheet then. */
        public boolean hadClaim(Long claimId) {
            return tables.getOrDefault("CLAIM", Map.of()).values().stream()
                    .anyMatch(row -> claimId.equals(((Number) row.get("ID")).longValue()));
        }

        List<Map<String, Object>> rows(String table) {
            return new ArrayList<>(tables.getOrDefault(table, Map.of()).values());
        }
    }

    /**
     * Every table kept under a sheet, each wholly replaced by its rows then, with how its rows are
     * found by sheet; in the order they are emptied (a table before any it refers to). They are filled
     * again in the reverse order.
     */
    private static final Map<String, String> TABLES = tables();

    private static Map<String, String> tables() {
        Map<String, String> t = new LinkedHashMap<>();
        String bySheet = "sheet_id = ?";
        String byPerson = "person_id IN (SELECT id FROM person WHERE sheet_id = ?)";
        String byPeriod = "period_id IN (SELECT id FROM period WHERE sheet_id = ?)";
        t.put("CREW_MEMBER", bySheet);
        t.put("CREW", bySheet);
        t.put("PLAN_CHANGE", bySheet);
        t.put("PLAN_PAUSE", bySheet);
        t.put("PLAN_CLAIM", bySheet);
        t.put("PLAN", bySheet);
        t.put("POOL_MEMBER", bySheet);
        t.put("POOL", bySheet);
        t.put("CLAIM", bySheet);
        t.put("STATEMENT", bySheet);
        t.put("PERSON_GRADE", byPerson);
        t.put("PERSON_TERMS", byPerson);
        t.put("PERSON_HOLD", byPerson);
        t.put("PERSON_RETIREMENT", byPerson);
        t.put("PERSON_ALIAS", byPerson);
        t.put("PERSON_PATRON", bySheet);
        t.put("PERSON_WATCH", bySheet);
        t.put("PERSON_SNAPSHOT", bySheet);
        t.put("HOLIDAY", bySheet);
        t.put("RETIRED_GRADE", bySheet);
        t.put("SHEET_TAG", bySheet);
        t.put("PERIOD_PERSON_TOTAL", byPeriod);
        t.put("PERIOD_PERSON_CARRIED", byPeriod);
        t.put("PERIOD_PERSON_OPENING", byPeriod);
        t.put("PERIOD_POOL_CUT", bySheet);
        t.put("CLAIM_SEQUENCE", bySheet);
        t.put("CLAIM_LOG", bySheet);
        t.put("CLAIM_COMMENT", bySheet);
        t.put("CLAIM_LINE", bySheet);
        t.put("CLAIM_SHARE", bySheet);
        t.put("RATE", bySheet);
        t.put("DATED_SETTING", bySheet);
        t.put("POLICY_VERSION", bySheet);
        t.put("SHEET_ROLE", bySheet);
        t.put("SHEET_PERMISSION", bySheet);
        t.put("STEWARD_DELEGATION", bySheet);
        t.put("PERIOD", bySheet);
        t.put("PERSON", bySheet);
        return t;
    }

    /** One as-of rebuild of a sheet at a time: two at once would wait on each other's rows. */
    private static final Map<String, Object> LOCKS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The lock to hold (outside the transaction) while rebuilding the sheet as of a date. */
    public static Object lockFor(String sheetId) {
        return LOCKS.computeIfAbsent(sheetId, id -> new Object());
    }

    private final JdbcTemplate jdbc;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entities;

    public SheetAsOf(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Rebuilds sheets, one after another, within one thrown-away transaction (see {@link #atEndOfMany}). */
    public interface Rebuild {

        /** Rebuild the sheet as it stood at the end of the date, with that date as its today; returns its rows then. */
        Rows sheet(String sheetId, LocalDate date);
    }

    /**
     * Run `work` in a transaction that is then thrown away, in which it may rebuild any number of sheets as each
     * stood at the end of a date (repositories and services called from it afterwards see them so); what `work`
     * returns is kept.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public <T> T atEndOfMany(Function<Rebuild, T> work) {
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        // a sheet rebuilt as of a date reads that date as its today, whatever preview the screen has
        return net.officefloor.hq.app.sheet.PreviewToday.suspended(() -> work.apply((sheetId, date) -> {
            entities.flush();
            entities.clear();
            Rows then = rows(sheetId, date);
            restore(sheetId, date, then);
            return then;
        }));
    }

    /**
     * Run `work` over the sheet as it stood at the end of `date` (repositories and services called from
     * it see it so), then throw that away; what `work` returns is kept.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public <T> T atEndOf(String sheetId, LocalDate date, Function<Rows, T> work) {
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        Rows then = rows(sheetId, date);
        restore(sheetId, date, then);
        return net.officefloor.hq.app.sheet.PreviewToday.suspended(() -> work.apply(then));
    }

    private Rows rows(String sheetId, LocalDate date) {
        Map<String, Map<String, Map<String, Object>>> tables = new HashMap<>();
        jdbc.query("SELECT table_name, row_key, present, row_data FROM row_history"
                + " WHERE sheet_id = ? AND change_day <= ? ORDER BY id", rs -> {
                    Map<String, Map<String, Object>> table = tables.computeIfAbsent(rs.getString(1),
                            t -> new LinkedHashMap<>());
                    if (rs.getBoolean(3)) {
                        table.put(rs.getString(2), deserialize(rs.getBytes(4)));
                    } else {
                        table.remove(rs.getString(2));
                    }
                }, sheetId, date);
        return new Rows(tables);
    }

    private void restore(String sheetId, LocalDate date, Rows then) {
        for (Map.Entry<String, String> table : TABLES.entrySet()) {
            jdbc.update("DELETE FROM " + table.getKey() + " WHERE " + table.getValue(), sheetId);
        }
        List<Map<String, Object>> sheet = then.rows("SHEET");
        if (sheet.isEmpty()) {
            // the sheet had not been started by then: it stands as a new one
            jdbc.update("UPDATE sheet SET last_claim_number = 0, policy_date = NULL, period_numbering_from = NULL,"
                    + " grace_days = NULL, escalate_after = NULL, review_sla = NULL, pending_sla = NULL, max_open = NULL, score_mid = NULL, score_high = NULL, score_log = FALSE, proof_kinds = NULL, alert_threshold = NULL, fiscal_start_month = 1, archived = FALSE, last_settle_batch = 0 WHERE id = ?", sheetId);
        }
        for (Map<String, Object> row : sheet) {
            update("SHEET", row);
        }
        jdbc.update("UPDATE sheet SET today_date = ? WHERE id = ?", date, sheetId);
        List<String> fill = new ArrayList<>(TABLES.keySet());
        java.util.Collections.reverse(fill);
        for (String table : fill) {
            then.rows(table).forEach(row -> insert(table, row));
        }
        restoreAncestorRates(sheetId, date);
    }

    /** The rates of the sheets the sheet's rates fall back to (its parents, up to three levels up,
     *  then the sheet it was cloned from with its parents and source, and so on: see
     *  {@link net.officefloor.hq.app.rate.RateLookup#chain}), each as it stood at the end of the date too. */
    private void restoreAncestorRates(String sheetId, LocalDate date) {
        List<String> seen = new ArrayList<>();
        String source = sheetId;
        while (source != null && !seen.contains(source)) {
            String id = source;
            int levels = 0;
            while (id != null && levels <= net.officefloor.hq.app.rate.RateLookup.LEVELS && !seen.contains(id)) {
                seen.add(id);
                if (levels > 0 || !id.equals(sheetId)) {
                    // read before emptying: emptying the rates writes their removal to the history too
                    List<Map<String, Object>> then = rows(id, date).rows("RATE");
                    jdbc.update("DELETE FROM rate WHERE sheet_id = ?", id);
                    then.forEach(row -> insert("RATE", row));
                }
                levels++;
                id = parentOf(id);
            }
            source = clonedFromOf(source);
        }
    }

    private String parentOf(String sheetId) {
        List<String> parent = jdbc.queryForList("SELECT parent_id FROM sheet WHERE id = ?", String.class, sheetId);
        return parent.isEmpty() ? null : parent.get(0);
    }

    private String clonedFromOf(String sheetId) {
        List<String> from = jdbc.queryForList("SELECT cloned_from FROM sheet WHERE id = ?", String.class, sheetId);
        return from.isEmpty() ? null : from.get(0);
    }

    private void update(String table, Map<String, Object> row) {
        List<String> sets = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        row.forEach((column, value) -> {
            if (!"ID".equals(column)) {
                sets.add(column + " = ?");
                args.add(value);
            }
        });
        args.add(row.get("ID"));
        jdbc.update("UPDATE " + table + " SET " + String.join(", ", sets) + " WHERE id = ?", args.toArray());
    }

    private void insert(String table, Map<String, Object> row) {
        // a row since moved to another sheet (a statement carried by a transfer) is still there under
        // its id: it is taken back as it stood then (all of it thrown away with the rebuild)
        if (row.get("ID") != null) {
            Integer there = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE id = ?", Integer.class,
                    row.get("ID"));
            if (there != null && there > 0) {
                update(table, row);
                return;
            }
        }
        String columns = String.join(", ", row.keySet());
        String marks = String.join(", ", row.keySet().stream().map(c -> "?").toList());
        jdbc.update("INSERT INTO " + table + " (" + columns + ") VALUES (" + marks + ")", row.values().toArray());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> deserialize(byte[] bytes) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            return (Map<String, Object>) in.readObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
