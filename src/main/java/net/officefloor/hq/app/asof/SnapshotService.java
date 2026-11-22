package net.officefloor.hq.app.asof;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet as it stood after each change, and lays a kept state out for an as-of view.
 *
 * <p>Every table holding a sheet's rows is found from the schema itself: the sheet table, every
 * table with a {@code sheet_id} column, and every table whose foreign key leads to one of those. So
 * a table a later change adds is kept, and shown as of a date, without any change here.
 *
 * <p>An as-of view reads from the {@value #SHADOW} schema: a copy of every table's columns, with no
 * constraints. Within the view's transaction the kept rows are written there, the sheet's today is
 * set to the as-of date, and the session reads from that schema; the transaction is then rolled
 * back, so nothing stays and nothing touches the stored sheet.
 */
@Service
public class SnapshotService {

    static final String SHADOW = "ASOF_VIEW";
    private static final String MAIN = "PUBLIC";
    private static final String SNAPSHOT_TABLE = "SHEET_SNAPSHOT";
    // A sheet's added grades are not dated: once added, a grade is a grade of the sheet on every
    // date, as the built-in grades are, so an as-of view reads them as the store holds them now.
    private static final Set<String> NOT_KEPT = Set.of(SNAPSHOT_TABLE, "FLYWAY_SCHEMA_HISTORY", "SHEET_GRADE");

    /** One kept table: its name, and the condition (one sheet-id parameter) picking a sheet's rows. */
    private record Kept(String table, String where) {
    }

    /** A table's rows as kept: its column names and its rows' values. */
    private record Rows(List<String> columns, List<Object[]> values) implements Serializable {
    }

    private final JdbcTemplate jdbc;
    /** One as-of view at a time is laid out in the shadow schema. */
    private final java.util.concurrent.locks.ReentrantLock viewing = new java.util.concurrent.locks.ReentrantLock(true);
    private volatile List<Kept> kept;

    public SnapshotService(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    /** Held while an as-of view is laid out in the shadow schema: one view at a time. */
    public java.util.concurrent.locks.ReentrantLock viewing() {
        return viewing;
    }

    /** Takes the sheet as it stands now, kept as of the date. */
    @Transactional
    public void take(String sheet, LocalDate on) {
        Map<String, Rows> rows = rowsNow(sheet);
        List<String> parent = jdbc.queryForList("SELECT parent_id FROM " + MAIN + ".SHEET WHERE id = ?", String.class,
                sheet);
        jdbc.update("INSERT INTO " + MAIN + "." + SNAPSHOT_TABLE
                + " (sheet_id, taken_on, rows_data, parent_id) VALUES (?, ?, ?, ?)", sheet, on, serialize(rows),
                parent.isEmpty() || parent.get(0) == null || parent.get(0).isBlank() ? null : parent.get(0).strip());
    }

    /** The sheet's rows in every kept table as the store holds them now. */
    private Map<String, Rows> rowsNow(String sheet) {
        Map<String, Rows> rows = new LinkedHashMap<>();
        for (Kept k : kept()) {
            rows.put(k.table(), jdbc.query("SELECT * FROM " + MAIN + "." + q(k.table()) + " WHERE " + k.where(),
                    rs -> {
                        ResultSetMetaData md = rs.getMetaData();
                        List<String> columns = new ArrayList<>();
                        for (int i = 1; i <= md.getColumnCount(); i++) {
                            columns.add(md.getColumnName(i));
                        }
                        List<Object[]> values = new ArrayList<>();
                        while (rs.next()) {
                            Object[] row = new Object[columns.size()];
                            for (int i = 0; i < row.length; i++) {
                                row[i] = rs.getObject(i + 1);
                            }
                            values.add(row);
                        }
                        return new Rows(columns, values);
                    }, sheetArgs(k.where(), sheet)));
        }
        return rows;
    }

    /** Whether anything has been kept for the sheet. */
    @Transactional(readOnly = true)
    public boolean any(String sheet) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + MAIN + "." + SNAPSHOT_TABLE + " WHERE sheet_id = ?",
                Integer.class, sheet);
        return n != null && n > 0;
    }

    /** The sheet's today as the store holds it now; null for a sheet never loaded. */
    @Transactional(readOnly = true)
    public LocalDate today(String sheet) {
        List<LocalDate> d = jdbc.queryForList("SELECT today FROM " + MAIN + ".SHEET WHERE id = ?", LocalDate.class, sheet);
        return d.isEmpty() ? null : d.get(0);
    }

    /**
     * Within the caller's transaction: lays out in the shadow schema the sheet as it stood at the
     * end of the date (the last state kept on or before it, else the first kept), with the date as
     * its today, and points the session at the shadow schema. The caller must call {@link #leave}
     * and roll back.
     */
    public void enter(String sheet, LocalDate asOf) {
        ensureShadow();
        layOut(sheet, asOf);
        layOutAncestors(sheet);
        jdbc.execute("SET SCHEMA " + SHADOW);
    }

    /** How many levels of parent sheets an as-of view lays out (as many as a rate is looked up through). */
    private static final int ANCESTOR_LEVELS = 3;

    /**
     * Writes into the shadow schema the sheets above the laid-out sheet (the parent it had on the
     * date, then that one's parent, and so on), each as the store holds it now: what the sheet
     * falls back on from its parent (its rates, say) is read as the parent stands. A sheet that was
     * cloned also has the sheet it was cloned from laid out, with that one's parents and source.
     */
    private void layOutAncestors(String sheet) {
        Set<String> laid = new java.util.HashSet<>();
        laid.add(sheet);
        layOutAbove(sheet, laid);
    }

    private void layOutAbove(String sheet, Set<String> laid) {
        String at = sheet;
        for (int level = 0; level < ANCESTOR_LEVELS; level++) {
            String parent = column(at, "parent_id");
            if (parent == null || !laid.add(parent)) {
                break;
            }
            write(rowsNow(parent));
            at = parent;
        }
        String source = column(sheet, "clone_source_id");
        if (source != null && laid.add(source)) {
            write(rowsNow(source));
            layOutAbove(source, laid);
        }
    }

    /** The sheet's id-valued column as laid out in the shadow schema; null when blank. */
    private String column(String sheet, String column) {
        List<String> v = jdbc.queryForList("SELECT " + column + " FROM " + SHADOW + ".SHEET WHERE id = ?",
                String.class, sheet);
        return v.isEmpty() || v.get(0) == null || v.get(0).isBlank() ? null : v.get(0).strip();
    }

    /**
     * As {@link #enter}, for the sheet and every sheet that is, or ever was, below it in the tree:
     * each laid out as it stood at the end of the date, with the date as its today. Each laid-out
     * sheet names the parent it had then, so the tree read from the shadow schema is the tree as it
     * stood on the date.
     */
    public void enterTree(String sheet, LocalDate asOf) {
        ensureShadow();
        Set<String> laid = new java.util.HashSet<>();
        java.util.Deque<String> todo = new java.util.ArrayDeque<>();
        todo.add(sheet);
        while (!todo.isEmpty()) {
            String s = todo.poll();
            if (!laid.add(s)) {
                continue;
            }
            layOut(s, asOf);
            todo.addAll(jdbc.queryForList("SELECT id FROM " + MAIN + ".SHEET WHERE parent_id = ?", String.class, s));
            todo.addAll(jdbc.queryForList("SELECT DISTINCT sheet_id FROM " + MAIN + "." + SNAPSHOT_TABLE
                    + " WHERE parent_id = ?", String.class, s));
        }
        jdbc.execute("SET SCHEMA " + SHADOW);
    }

    /** Writes the sheet's kept rows for the end of the date into the shadow schema, the date as its today. */
    private void layOut(String sheet, LocalDate asOf) {
        List<byte[]> found = jdbc.query("SELECT rows_data FROM " + MAIN + "." + SNAPSHOT_TABLE
                + " WHERE sheet_id = ? AND taken_on <= ? ORDER BY id DESC LIMIT 1",
                (rs, i) -> rs.getBytes(1), sheet, asOf);
        if (found.isEmpty()) {
            found = jdbc.query("SELECT rows_data FROM " + MAIN + "." + SNAPSHOT_TABLE
                    + " WHERE sheet_id = ? ORDER BY id ASC LIMIT 1", (rs, i) -> rs.getBytes(1), sheet);
        }
        if (!found.isEmpty()) {
            write(deserialize(found.get(0)));
            jdbc.update("UPDATE " + SHADOW + ".SHEET SET today = ? WHERE id = ?", asOf, sheet);
        }
    }

    /** Writes the rows into the shadow schema. */
    private void write(Map<String, Rows> rows) {
        for (Map.Entry<String, Rows> e : rows.entrySet()) {
            Rows r = e.getValue();
            if (r.values().isEmpty()) {
                continue;
            }
            String sql = "INSERT INTO " + SHADOW + "." + q(e.getKey()) + " (" + String.join(", ", quoted(r.columns()))
                    + ") VALUES (" + String.join(", ", r.columns().stream().map(c -> "?").toList()) + ")";
            jdbc.batchUpdate(sql, r.values());
        }
    }

    /** Points the session back at the stored sheet. */
    public void leave() {
        jdbc.execute("SET SCHEMA " + MAIN);
    }

    private static String q(String name) {
        return "\"" + name + "\"";
    }

    private static List<String> quoted(List<String> columns) {
        return columns.stream().map(c -> "\"" + c + "\"").toList();
    }

    private volatile boolean shadowReady;

    private synchronized void ensureShadow() {
        if (shadowReady) {
            return;
        }
        // DDL outside the caller's transaction, on a connection of its own.
        try (Connection c = jdbc.getDataSource().getConnection()) {
            var st = c.createStatement();
            st.execute("CREATE SCHEMA IF NOT EXISTS " + SHADOW);
            for (String table : tables(c.getMetaData())) {
                if (table.equalsIgnoreCase("FLYWAY_SCHEMA_HISTORY")) {
                    continue;
                }
                st.execute("CREATE TABLE IF NOT EXISTS " + SHADOW + "." + q(table) + " AS SELECT * FROM " + MAIN + "."
                        + q(table) + " WITH NO DATA");
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        shadowReady = true;
    }

    /** Every table in the main schema (the snapshots themselves among them, so every name resolves). */
    private static List<String> tables(DatabaseMetaData md) throws SQLException {
        List<String> tables = new ArrayList<>();
        try (ResultSet rs = md.getTables(null, MAIN, "%", new String[] {"TABLE", "BASE TABLE"})) {
            while (rs.next()) {
                tables.add(rs.getString("TABLE_NAME"));
            }
        }
        return tables;
    }

    private List<Kept> kept() {
        List<Kept> k = kept;
        if (k == null) {
            k = findKept();
            kept = k;
        }
        return k;
    }

    /** The tables holding a sheet's rows, and how to pick them. */
    private List<Kept> findKept() {
        try (Connection c = jdbc.getDataSource().getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            Map<String, String> where = new LinkedHashMap<>();
            List<String> rest = new ArrayList<>();
            for (String t : tables(md)) {
                if (NOT_KEPT.contains(t.toUpperCase(Locale.ROOT))) {
                    continue;
                }
                if (t.equalsIgnoreCase("SHEET")) {
                    where.put(t, "ID = ?");
                } else if (hasColumn(md, t, "SHEET_ID")) {
                    where.put(t, "SHEET_ID = ?");
                } else {
                    rest.add(t);
                }
            }
            // A table with no sheet column keeps each row that any of its foreign keys leads from to
            // a row kept for the sheet (a pool member may name a person or another pool).
            boolean progress = true;
            while (progress && !rest.isEmpty()) {
                progress = false;
                for (String t : new ArrayList<>(rest)) {
                    List<String> via = new ArrayList<>();
                    boolean waiting = false;
                    try (ResultSet fk = md.getImportedKeys(null, MAIN, t)) {
                        while (fk.next()) {
                            String parent = fk.getString("PKTABLE_NAME");
                            if (where.containsKey(parent)) {
                                via.add("\"" + fk.getString("FKCOLUMN_NAME") + "\" IN (SELECT \""
                                        + fk.getString("PKCOLUMN_NAME") + "\" FROM " + MAIN + "." + q(parent) + " WHERE "
                                        + where.get(parent) + ")");
                            } else if (rest.contains(parent) && !parent.equals(t)) {
                                waiting = true;
                            }
                        }
                    }
                    if (!via.isEmpty() && !waiting) {
                        where.put(t, via.size() == 1 ? via.get(0) : "(" + String.join(" OR ", via) + ")");
                        rest.remove(t);
                        progress = true;
                    }
                }
                if (!progress) {
                    // parents still unresolved wait no longer: keep through the keys already known
                    for (String t : new ArrayList<>(rest)) {
                        List<String> via = new ArrayList<>();
                        try (ResultSet fk = md.getImportedKeys(null, MAIN, t)) {
                            while (fk.next()) {
                                String parent = fk.getString("PKTABLE_NAME");
                                if (where.containsKey(parent)) {
                                    via.add("\"" + fk.getString("FKCOLUMN_NAME") + "\" IN (SELECT \""
                                            + fk.getString("PKCOLUMN_NAME") + "\" FROM " + MAIN + "." + q(parent)
                                            + " WHERE " + where.get(parent) + ")");
                                }
                            }
                        }
                        if (!via.isEmpty()) {
                            where.put(t, via.size() == 1 ? via.get(0) : "(" + String.join(" OR ", via) + ")");
                            rest.remove(t);
                            progress = true;
                            break;
                        }
                    }
                }
            }
            return where.entrySet().stream().map(e -> new Kept(e.getKey(), e.getValue())).toList();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The sheet id once for each parameter of the where clause. */
    private static Object[] sheetArgs(String where, String sheet) {
        Object[] args = new Object[(int) where.chars().filter(ch -> ch == '?').count()];
        java.util.Arrays.fill(args, sheet);
        return args;
    }

    private static boolean hasColumn(DatabaseMetaData md, String table, String column) throws SQLException {
        try (ResultSet rs = md.getColumns(null, MAIN, table, column)) {
            return rs.next();
        }
    }

    private static byte[] serialize(Map<String, Rows> rows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ObjectOutputStream o = new ObjectOutputStream(out)) {
            o.writeObject(new LinkedHashMap<>(rows));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Rows> deserialize(byte[] data) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(data))) {
            return (Map<String, Rows>) in.readObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
