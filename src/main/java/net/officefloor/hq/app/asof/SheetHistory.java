package net.officefloor.hq.app.asof;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import net.officefloor.hq.app.sheet.TodayChanging;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The whole sheet as it stood at the end of a past day, for showing the screen as of a date.
 *
 * <p>As the sheet's today moves off a day, every row the sheet owns is recorded: the sheet row, every table with a
 * {@code sheet_id}, and every table reaching one of those through a foreign key (a person's grades and holds, a
 * period's totals, ...). The tables are found from the schema, so a table a later change adds is recorded too. A record
 * holds every change made while the today was on or before that day, and none made later.
 *
 * <p>{@link #show} puts such a record in place of the sheet's live rows, inside the caller's transaction, which the
 * caller rolls back: everything read in between — every figure, flag, list and line — is the sheet as it stood then.
 */
@Component
public class SheetHistory {

    /** One table the sheet owns: how to select its rows, and how to put them back. */
    /** {@code keys}: the table's primary key columns (none: it has none). */
    private record Owned(String table, String scope, List<String> columns, List<String> insertable, String orderBy,
                         List<String> keys) {}

    private static final String SHEET = "SHEET";
    private static final String SHEET_ID = "SHEET_ID";

    private final JdbcTemplate jdbc;
    private final DataSource dataSource;
    /** The owned tables, parents before children; worked out once from the schema. */
    private volatile List<Owned> owned;
    private volatile Owned sheet;
    private volatile List<String> sheetDefaulted;

    public SheetHistory(JdbcTemplate jdbc, DataSource dataSource) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
    }

    /** Record the sheet as it stands at the end of the day the today is moving off. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onTodayChanging(TodayChanging changing) {
        tables();
        String sheetId = changing.sheetId();
        LinkedHashMap<String, ArrayList<LinkedHashMap<String, Object>>> state = new LinkedHashMap<>();
        state.put(SHEET, rows(sheet, sheetId));
        for (Owned t : owned) state.put(t.table(), rows(t, sheetId));
        jdbc.update("insert into asof_sheet_state (sheet_id, end_of, state) values (?, ?, ?)",
                sheetId, Date.valueOf(changing.from()), serialise(state));
    }

    /**
     * Put the sheet as it stood at the end of {@code asOf} in place of its live rows, with {@code asOf} as its today,
     * inside the caller's transaction (which must be rolled back). On or after the sheet's today that is the sheet as
     * it is now; before it, the latest record made at or before that day; before any, an empty sheet.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void show(String sheetId, LocalDate asOf) {
        tables();
        List<Date> today = jdbc.queryForList("select today from sheet where id = ?", Date.class, sheetId);
        if (today.isEmpty()) return; // never loaded: nothing on it then either
        if (asOf.isBefore(today.get(0).toLocalDate())) {
            List<byte[]> found = jdbc.query(
                    "select state from asof_sheet_state where sheet_id = ? and end_of <= ? order by id desc limit 1",
                    (rs, n) -> rs.getBytes(1), sheetId, Date.valueOf(asOf));
            Map<String, List<Map<String, Object>>> state = found.isEmpty() ? Map.of() : deserialise(found.get(0));
            for (int i = owned.size() - 1; i >= 0; i--) {
                jdbc.update("delete from " + owned.get(i).table() + " where " + owned.get(i).scope(), sheetId);
            }
            for (Owned t : owned) {
                // a row that has since left the sheet under the same key (a person transferred to another sheet with
                // their claims, say) is put back in place of where it is now: the caller rolls it all back
                String insert = (t.keys().isEmpty() ? "insert into " : "merge into ") + t.table() + " ("
                        + String.join(", ", t.insertable()) + ")"
                        + (t.keys().isEmpty() ? "" : " key (" + String.join(", ", t.keys()) + ")") + " values ("
                        + t.insertable().stream().map(c -> "?").collect(Collectors.joining(", ")) + ")";
                for (Map<String, Object> row : state.getOrDefault(t.table(), List.of())) {
                    jdbc.update(insert, t.insertable().stream().map(row::get).toArray());
                }
            }
            List<Map<String, Object>> sheetRows = state.getOrDefault(SHEET, List.of());
            if (!sheetRows.isEmpty()) {
                Map<String, Object> row = sheetRows.get(0);
                List<String> cols = sheet.insertable().stream().filter(c -> !c.equals("ID")).toList();
                jdbc.update("update sheet set " + cols.stream().map(c -> c + " = ?").collect(Collectors.joining(", "))
                        + " where id = ?", appended(cols.stream().map(row::get).toList(), sheetId));
            } else if (!sheetDefaulted.isEmpty()) {
                jdbc.update("update sheet set " + sheetDefaulted.stream().map(c -> c + " = default")
                        .collect(Collectors.joining(", ")) + " where id = ?", sheetId);
            }
        }
        jdbc.update("update sheet set today = ? where id = ?", Date.valueOf(asOf), sheetId);
    }

    /** Whether an ancestor of {@code sheetId} is left as it is now when {@code sheetId} is shown as of {@code asOf}: it
     *  has no history of its own (its today has never moved), and it already existed when the record of
     *  {@code sheetId} shown for that date was taken. Otherwise it is shown as it stood then like any sheet. */
    @Transactional(readOnly = true)
    public boolean keptAsNow(String ancestorId, String sheetId, LocalDate asOf) {
        boolean ownPast = !jdbc.queryForList("select 1 from asof_sheet_state where sheet_id = ? limit 1", Integer.class,
                ancestorId).isEmpty();
        if (ownPast) return false;
        List<java.sql.Timestamp> recorded = jdbc.queryForList(
                "select recorded_at from asof_sheet_state where sheet_id = ? and end_of <= ? order by id desc limit 1",
                java.sql.Timestamp.class, sheetId, Date.valueOf(asOf));
        List<java.sql.Timestamp> created = jdbc.queryForList("select created_at from sheet where id = ?",
                java.sql.Timestamp.class, ancestorId);
        return !recorded.isEmpty() && !created.isEmpty() && !created.get(0).after(recorded.get(0));
    }

    /** Whether {@code asOf} is before the sheet's today (a sheet never loaded has no past). */
    @Transactional(readOnly = true)
    public boolean isPast(String sheetId, LocalDate asOf) {
        List<Date> today = jdbc.queryForList("select today from sheet where id = ?", Date.class, sheetId);
        return !today.isEmpty() && asOf.isBefore(today.get(0).toLocalDate());
    }

    private static Object[] appended(List<Object> values, Object last) {
        List<Object> all = new ArrayList<>(values);
        all.add(last);
        return all.toArray();
    }

    private ArrayList<LinkedHashMap<String, Object>> rows(Owned t, String sheetId) {
        ArrayList<LinkedHashMap<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : jdbc.queryForList("select " + String.join(", ", t.columns()) + " from "
                + t.table() + " where " + t.scope() + t.orderBy(), sheetId)) {
            LinkedHashMap<String, Object> row = new LinkedHashMap<>();
            r.forEach((k, v) -> row.put(k.toUpperCase(Locale.ROOT), v));
            rows.add(row);
        }
        return rows;
    }

    // ---- the tables the sheet owns, from the schema ----------------------------------------------------------------

    private void tables() {
        if (owned != null) return;
        synchronized (this) {
            if (owned != null) return;
            try (Connection con = dataSource.getConnection()) {
                discover(con.getMetaData(), con.getSchema());
            } catch (SQLException e) {
                throw new IllegalStateException("cannot read the schema", e);
            }
        }
    }

    private void discover(DatabaseMetaData meta, String schema) throws SQLException {
        Map<String, List<String>> columns = new LinkedHashMap<>();
        Map<String, List<String>> insertable = new HashMap<>();
        Map<String, List<String>> defaulted = new HashMap<>();
        try (ResultSet rs = meta.getTables(null, schema, "%", new String[]{"TABLE"})) {
            while (rs.next()) {
                String t = rs.getString("TABLE_NAME").toUpperCase(Locale.ROOT);
                // the history itself, and the statements' own as-of records, are not part of what is shown
                if (t.startsWith("ASOF_") || t.startsWith("FLYWAY")) continue;
                columns.put(t, new ArrayList<>());
                insertable.put(t, new ArrayList<>());
                defaulted.put(t, new ArrayList<>());
            }
        }
        for (String t : columns.keySet()) {
            try (ResultSet rs = meta.getColumns(null, schema, t, "%")) {
                while (rs.next()) {
                    String c = rs.getString("COLUMN_NAME").toUpperCase(Locale.ROOT);
                    columns.get(t).add(c);
                    if (!"YES".equalsIgnoreCase(rs.getString("IS_GENERATEDCOLUMN"))) insertable.get(t).add(c);
                    if (rs.getString("COLUMN_DEF") != null && !c.equals("TODAY")) defaulted.get(t).add(c);
                }
            }
        }
        // the scope of each owned table: its own sheet_id, or a foreign key to an owned table
        Map<String, String> scope = new LinkedHashMap<>();
        Map<String, Set<String>> parents = new HashMap<>();
        for (String t : columns.keySet()) {
            if (!t.equals(SHEET) && columns.get(t).contains(SHEET_ID)) scope.put(t, SHEET_ID + " = ?");
            Set<String> ps = new LinkedHashSet<>();
            try (ResultSet rs = meta.getImportedKeys(null, schema, t)) {
                while (rs.next()) ps.add(rs.getString("PKTABLE_NAME").toUpperCase(Locale.ROOT));
            }
            ps.remove(t);
            parents.put(t, ps);
        }
        boolean grew = true;
        while (grew) {
            grew = false;
            for (String t : columns.keySet()) {
                if (t.equals(SHEET) || scope.containsKey(t)) continue;
                try (ResultSet rs = meta.getImportedKeys(null, schema, t)) {
                    while (rs.next()) {
                        String parent = rs.getString("PKTABLE_NAME").toUpperCase(Locale.ROOT);
                        if (!scope.containsKey(parent)) continue;
                        scope.put(t, rs.getString("FKCOLUMN_NAME") + " in (select " + rs.getString("PKCOLUMN_NAME")
                                + " from " + parent + " where " + scope.get(parent) + ")");
                        grew = true;
                        break;
                    }
                }
            }
        }
        // parents before children
        List<String> ordered = new ArrayList<>();
        Set<String> placed = new LinkedHashSet<>();
        while (ordered.size() < scope.size()) {
            boolean moved = false;
            for (String t : scope.keySet()) {
                if (placed.contains(t)) continue;
                boolean ready = parents.get(t).stream().noneMatch(p -> scope.containsKey(p) && !placed.contains(p));
                if (ready) {
                    ordered.add(t);
                    placed.add(t);
                    moved = true;
                }
            }
            if (!moved) throw new IllegalStateException("the sheet's tables reference each other in a cycle");
        }
        List<Owned> list = new ArrayList<>();
        for (String t : ordered) {
            List<String> keys = primaryKeys(meta, schema, t);
            list.add(new Owned(t, scope.get(t), columns.get(t), insertable.get(t),
                    keys.isEmpty() ? "" : " order by " + String.join(", ", keys),
                    keys.stream().allMatch(insertable.get(t)::contains) ? keys : List.of()));
        }
        sheet = new Owned(SHEET, "ID = ?", columns.get(SHEET), insertable.get(SHEET), "", List.of("ID"));
        sheetDefaulted = defaulted.get(SHEET);
        owned = List.copyOf(list);
    }

    private static List<String> primaryKeys(DatabaseMetaData meta, String schema, String table) throws SQLException {
        Map<Integer, String> keys = new java.util.TreeMap<>();
        try (ResultSet rs = meta.getPrimaryKeys(null, schema, table)) {
            while (rs.next()) keys.put(rs.getInt("KEY_SEQ"), rs.getString("COLUMN_NAME").toUpperCase(Locale.ROOT));
        }
        return List.copyOf(keys.values());
    }

    // ---- the stored form -------------------------------------------------------------------------------------------

    private static byte[] serialise(Object state) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(state);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<Map<String, Object>>> deserialise(byte[] state) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(state))) {
            // only the collections and column values this class writes
            in.setObjectInputFilter(info -> {
                Class<?> c = info.serialClass();
                while (c != null && c.isArray()) c = c.getComponentType();
                return c == null || c.isPrimitive() || c.getName().startsWith("java.")
                        ? java.io.ObjectInputFilter.Status.ALLOWED : java.io.ObjectInputFilter.Status.REJECTED;
            });
            return (Map<String, List<Map<String, Object>>>) in.readObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
