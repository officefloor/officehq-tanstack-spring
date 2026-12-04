package net.officefloor.hq.app.asof;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Every row kept for one sheet, across every table, read out as one value and put back.
 *
 * The tables are found from the schema, so a table a later change adds is covered without
 * listing it here: a table belongs to a sheet through its {@code sheet_id}, or through the person,
 * period or claim it belongs to; the sheet's own row is the {@code sheet} table's. Rows are put
 * back parents first (and removed children first), as the foreign keys require.
 *
 * Reading and putting back both run on the caller's transaction.
 */
@Component
public class SheetState {

    private static final Logger LOG = LoggerFactory.getLogger(SheetState.class);

    /**
     * Tables that are not part of a sheet's state. The grades added to a sheet are its grade list,
     * not dated: once added, a grade is listed in every view of the sheet, an as-of view included.
     */
    private static final Set<String> NOT_STATE = Set.of("SHEET_SNAPSHOT", "FLYWAY_SCHEMA_HISTORY", "GRADE_ADDED");

    /** A sheet's rows: table name to its column names and rows, parents first. */
    public record Rows(LinkedHashMap<String, List<String>> columns, LinkedHashMap<String, List<Object[]>> rows)
            implements java.io.Serializable {
    }

    /** A sheet-scoped table and the condition (one parameter: the sheet id) picking the sheet's rows. */
    private record Scoped(String name, String where, boolean hasId, List<Ref> refs) {
    }

    /** A foreign key: {@code column} holds the id of a row of {@code parent}. */
    private record Ref(String column, String parent) {
    }

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;
    private volatile List<Scoped> tables;

    public SheetState(DataSource dataSource) {
        this.dataSource = dataSource;
        this.jdbc = new JdbcTemplate(dataSource);
    }

    /** The sheet's state now: every row of it, as one serialized value. */
    public byte[] capture(String sheetId) {
        LinkedHashMap<String, List<String>> columns = new LinkedHashMap<>();
        LinkedHashMap<String, List<Object[]>> rows = new LinkedHashMap<>();
        for (Scoped t : tables()) {
            jdbc.query("SELECT * FROM " + t.name() + " WHERE " + t.where(), rs -> {
                ResultSetMetaData md = rs.getMetaData();
                List<String> cols = new ArrayList<>();
                for (int i = 1; i <= md.getColumnCount(); i++) {
                    cols.add(md.getColumnName(i));
                }
                List<Object[]> list = new ArrayList<>();
                while (rs.next()) {
                    Object[] row = new Object[cols.size()];
                    for (int i = 0; i < row.length; i++) {
                        row[i] = rs.getObject(i + 1);
                    }
                    list.add(row);
                }
                columns.put(t.name(), cols);
                rows.put(t.name(), list);
                return null;
            }, sheetId);
        }
        return serialize(new Rows(columns, rows));
    }

    /**
     * Puts the sheet back as {@code state} has it (null: as it stood before anything was changed
     * on it), with {@code today} as its today. Meant for a transaction that is rolled back.
     */
    public void restore(String sheetId, byte[] state, LocalDate today) {
        List<Scoped> scoped = tables();
        Rows saved = state == null ? null : deserialize(state);
        for (int i = scoped.size() - 1; i >= 0; i--) {
            Scoped t = scoped.get(i);
            if (!t.name().equals("SHEET")) {
                jdbc.update("DELETE FROM " + t.name() + " WHERE " + t.where(), sheetId);
            }
        }
        if (saved == null || !saved.rows().containsKey("SHEET") || saved.rows().get("SHEET").isEmpty()) {
            List<String> cols = jdbc.queryForList(
                    "SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = SCHEMA() AND TABLE_NAME = 'SHEET'",
                    String.class);
            String set = cols.stream()
                    .filter(c -> !Set.of("ID", "CREATED_AT", "TODAY").contains(c.toUpperCase(Locale.ROOT)))
                    .map(c -> c + " = DEFAULT")
                    .collect(Collectors.joining(", "));
            if (!set.isEmpty()) {
                jdbc.update("UPDATE sheet SET " + set + " WHERE id = ?", sheetId);
            }
        }
        if (saved != null) {
            displace(scoped, saved);
            for (Scoped t : scoped) {
                List<String> cols = saved.columns().get(t.name());
                List<Object[]> rows = saved.rows().get(t.name());
                if (cols == null || rows == null || rows.isEmpty()) {
                    continue;
                }
                if (t.name().equals("SHEET")) {
                    List<String> set = cols.stream().filter(c -> !c.equalsIgnoreCase("ID")).toList();
                    Object[] row = rows.get(0);
                    Object[] args = new Object[set.size() + 1];
                    int a = 0;
                    for (int i = 0; i < cols.size(); i++) {
                        if (!cols.get(i).equalsIgnoreCase("ID")) {
                            args[a++] = row[i];
                        }
                    }
                    args[a] = sheetId;
                    jdbc.update("UPDATE sheet SET " + set.stream().map(c -> c + " = ?").collect(Collectors.joining(", "))
                            + " WHERE id = ?", args);
                } else {
                    String sql = "INSERT INTO " + t.name() + " (" + String.join(", ", cols) + ") VALUES ("
                            + cols.stream().map(c -> "?").collect(Collectors.joining(", ")) + ")";
                    jdbc.batchUpdate(sql, rows);
                }
            }
        }
        jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", today, sheetId);
    }

    /** Puts {@code today} in place of the sheet's today, on the caller's transaction. */
    public void previewToday(String sheetId, LocalDate today) {
        jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", today, sheetId);
    }

    /**
     * Rows the saved state holds may since have moved to another sheet (a transfer keeps their
     * ids): those rows, and every row that depends on them, are taken out of the way first, so the
     * saved rows can go back. Only ever on the rolled-back transaction a restore runs on.
     */
    private void displace(List<Scoped> scoped, Rows saved) {
        Map<String, Scoped> byName = new HashMap<>();
        scoped.forEach(t -> byName.put(t.name(), t));
        // the ids each table must give up, parents first
        Map<String, Set<Object>> displaced = new LinkedHashMap<>();
        for (Scoped t : scoped) {
            if (!t.hasId() || t.name().equals("SHEET")) {
                continue;
            }
            Set<Object> ids = new LinkedHashSet<>();
            List<String> cols = saved.columns().get(t.name());
            List<Object[]> rows = saved.rows().get(t.name());
            if (cols != null && rows != null) {
                int at = cols.stream().map(c -> c.toUpperCase(Locale.ROOT)).toList().indexOf("ID");
                if (at >= 0) {
                    for (Object[] row : rows) {
                        ids.addAll(jdbc.queryForList("SELECT id FROM " + t.name() + " WHERE id = ?", Object.class,
                                row[at]));
                    }
                }
            }
            for (Ref ref : t.refs()) {
                Set<Object> parents = displaced.get(ref.parent());
                if (parents == null || parents.isEmpty() || !byName.containsKey(ref.parent())) {
                    continue;
                }
                for (Object parent : parents) {
                    ids.addAll(jdbc.queryForList("SELECT id FROM " + t.name() + " WHERE " + ref.column() + " = ?",
                            Object.class, parent));
                }
            }
            displaced.put(t.name(), ids);
        }
        // children first, as the foreign keys require
        for (int i = scoped.size() - 1; i >= 0; i--) {
            Scoped t = scoped.get(i);
            if (!t.hasId()) {
                // a table without ids of its own: its rows go with the parents they belong to
                for (Ref ref : t.refs()) {
                    for (Object parent : displaced.getOrDefault(ref.parent(), Set.of())) {
                        jdbc.update("DELETE FROM " + t.name() + " WHERE " + ref.column() + " = ?", parent);
                    }
                }
                continue;
            }
            for (Object id : displaced.getOrDefault(t.name(), Set.of())) {
                jdbc.update("DELETE FROM " + t.name() + " WHERE id = ?", id);
            }
        }
    }

    /** The sheet-scoped tables, parents before children; found from the schema once. */
    private List<Scoped> tables() {
        List<Scoped> found = tables;
        if (found == null) {
            synchronized (this) {
                if (tables == null) {
                    tables = discover();
                }
                found = tables;
            }
        }
        return found;
    }

    private List<Scoped> discover() {
        try (Connection c = dataSource.getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            String schema = c.getSchema();
            List<String> names = new ArrayList<>();
            try (ResultSet rs = md.getTables(null, schema, "%", new String[] { "TABLE", "BASE TABLE" })) {
                while (rs.next()) {
                    names.add(rs.getString("TABLE_NAME").toUpperCase(Locale.ROOT));
                }
            }
            Map<String, Scoped> scoped = new HashMap<>();
            Map<String, Set<String>> parents = new HashMap<>();
            Map<String, Set<String>> columnsOf = new HashMap<>();
            Map<String, List<Ref>> refsOf = new HashMap<>();
            Map<String, String> whereOf = new HashMap<>();
            for (String name : names) {
                if (NOT_STATE.contains(name)) {
                    continue;
                }
                Set<String> cols = new LinkedHashSet<>();
                try (ResultSet rs = md.getColumns(null, schema, name, "%")) {
                    while (rs.next()) {
                        cols.add(rs.getString("COLUMN_NAME").toUpperCase(Locale.ROOT));
                    }
                }
                List<Ref> refs = new ArrayList<>();
                try (ResultSet rs = md.getImportedKeys(null, schema, name)) {
                    while (rs.next()) {
                        String parent = rs.getString("PKTABLE_NAME").toUpperCase(Locale.ROOT);
                        if (!parent.equals(name)) {
                            refs.add(new Ref(rs.getString("FKCOLUMN_NAME").toUpperCase(Locale.ROOT), parent));
                        }
                    }
                }
                columnsOf.put(name, cols);
                refsOf.put(name, refs);
                String where = null;
                if (name.equals("SHEET")) {
                    where = "ID = ?";
                } else if (cols.contains("SHEET_ID")) {
                    where = "SHEET_ID = ?";
                } else if (cols.contains("PERSON_ID")) {
                    where = "PERSON_ID IN (SELECT id FROM person WHERE sheet_id = ?)";
                } else if (cols.contains("CLAIM_ID")) {
                    where = "CLAIM_ID IN (SELECT id FROM claim WHERE sheet_id = ?)";
                } else if (cols.contains("PERIOD_ID")) {
                    where = "PERIOD_ID IN (SELECT id FROM period WHERE sheet_id = ?)";
                }
                if (where != null) {
                    whereOf.put(name, where);
                }
            }
            // a table with none of those columns belongs to a sheet through the row of a sheet's
            // table it refers to (a collection of a plan, say); links between sheets stay as they are
            boolean found = true;
            while (found) {
                found = false;
                for (String name : columnsOf.keySet().stream().sorted().toList()) {
                    if (whereOf.containsKey(name)) {
                        continue;
                    }
                    for (Ref ref : refsOf.get(name)) {
                        String parentWhere = whereOf.get(ref.parent());
                        if (parentWhere != null && !ref.parent().equals("SHEET")
                                && columnsOf.get(ref.parent()).contains("ID")) {
                            whereOf.put(name, ref.column() + " IN (SELECT id FROM " + ref.parent() + " WHERE "
                                    + parentWhere + ")");
                            found = true;
                            break;
                        }
                    }
                }
            }
            for (String name : columnsOf.keySet()) {
                String where = whereOf.get(name);
                if (where == null) {
                    LOG.warn("table {} is not kept per sheet: an as-of view shows it as it is now", name);
                    continue;
                }
                List<Ref> refs = refsOf.get(name);
                Set<String> ps = new LinkedHashSet<>();
                refs.forEach(r -> ps.add(r.parent()));
                scoped.put(name, new Scoped(name, where, columnsOf.get(name).contains("ID"), List.copyOf(refs)));
                parents.put(name, ps);
            }
            // parents first; ties by name, so the order is the same on every run
            List<Scoped> ordered = new ArrayList<>();
            Set<String> placed = new LinkedHashSet<>();
            List<String> pending = new ArrayList<>(scoped.keySet());
            pending.sort(null);
            while (!pending.isEmpty()) {
                String next = pending.stream()
                        .filter(n -> parents.get(n).stream().allMatch(p -> placed.contains(p) || !scoped.containsKey(p)))
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException("tables refer to each other in a cycle"));
                pending.remove(next);
                placed.add(next);
                ordered.add(scoped.get(next));
            }
            return List.copyOf(ordered);
        } catch (SQLException e) {
            throw new IllegalStateException("cannot read the schema", e);
        }
    }

    private static byte[] serialize(Rows rows) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(rows);
            out.flush();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Rows deserialize(byte[] state) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(state))) {
            return (Rows) in.readObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
