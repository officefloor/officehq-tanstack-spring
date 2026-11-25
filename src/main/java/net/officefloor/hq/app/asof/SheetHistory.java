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
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's history for the as-of view. After every change, the whole of a sheet's stored data is
 * kept as a snapshot stamped with the sheet's today; the sheet as of a date is rebuilt, inside a
 * transaction that is always rolled back, from the last snapshot recorded on or before that date.
 *
 * <p>The sheet's data is found from the schema itself: the {@code sheet} row, every table with a
 * {@code sheet_id}, and every table that references (through a foreign key) a row of one of those.
 * A table a later change adds is covered with nothing more to do.
 */
@Service
public class SheetHistory {

    private static final String SHEET = "SHEET";
    private static final Set<String> NOT_SHEET_DATA = Set.of("SHEET_SNAPSHOT", "FLYWAY_SCHEMA_HISTORY");

    /** One table of a sheet's data: how to select a sheet's rows (one parameter, the sheet id) and
     *  which columns are stored (generated columns are not). */
    private record Table(String name, String where, List<String> columns, List<String> keys) {}

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;
    private volatile Schema schema;

    /** The sheet's tables, the {@code sheet} table first and every other table after those it references. */
    private record Schema(Table sheet, List<Table> owned) {}

    public SheetHistory(DataSource dataSource) {
        this.dataSource = dataSource;
        this.jdbc = new JdbcTemplate(dataSource);
    }

    /** Whether any snapshot is kept for the sheet. */
    @Transactional(readOnly = true)
    public boolean isKept(String sheetId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sheet_snapshot WHERE sheet_ref = ?", Integer.class, sheetId);
        return n != null && n > 0;
    }

    /** Whether a change to the sheet was kept stamped on or before the date (its today then). */
    public boolean changedBy(String sheetId, LocalDate asOf) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sheet_snapshot WHERE sheet_ref = ? AND recorded_on IS NOT NULL AND recorded_on <= ?",
                Integer.class, sheetId, asOf);
        return n != null && n > 0;
    }

    /** Keeps the sheet as it stands now, stamped with its today; the first one kept (before any
     *  change) is kept undated, standing for every date before the first change. */
    @Transactional
    public void keep(String sheetId, boolean baseline) {
        List<LocalDate> today = jdbc.queryForList("SELECT today FROM sheet WHERE id = ?", LocalDate.class, sheetId);
        if (today.isEmpty()) {
            return;
        }
        if (baseline && isKept(sheetId)) {
            return;
        }
        byte[] data = serialize(read(sheetId));
        jdbc.update("INSERT INTO sheet_snapshot (sheet_ref, recorded_on, data) VALUES (?, ?, ?)",
                sheetId, baseline ? null : today.get(0), data);
    }

    /**
     * Rebuilds, in the caller's transaction (which must be rolled back), the sheet as it stood at the
     * end of the date: its data as the last snapshot recorded on or before the date holds it (or as
     * first loaded, when no change was made by then), with the date as its today.
     */
    public void rebuild(String sheetId, LocalDate asOf) {
        Optional<byte[]> data = jdbc.query(
                "SELECT data FROM sheet_snapshot WHERE sheet_ref = ? AND (recorded_on IS NULL OR recorded_on <= ?)"
                        + " ORDER BY CASE WHEN recorded_on IS NULL THEN 0 ELSE 1 END DESC, id DESC LIMIT 1",
                rs -> rs.next() ? Optional.of(rs.getBytes(1)) : Optional.<byte[]>empty(), sheetId, asOf);
        if (data.isPresent()) {
            write(sheetId, deserialize(data.get()));
        }
        jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", asOf, sheetId);
    }

    /** Sets only the sheet's today (to be rolled back): its records are left as they stand. */
    public void previewToday(String sheetId, LocalDate date) {
        jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", date, sheetId);
    }

    private Map<String, List<Object[]>> read(String sheetId) {
        Schema s = schema();
        Map<String, List<Object[]>> rows = new LinkedHashMap<>();
        rows.put(s.sheet().name(), select(s.sheet(), sheetId));
        for (Table t : s.owned()) {
            rows.put(t.name(), select(t, sheetId));
        }
        return rows;
    }

    private List<Object[]> select(Table t, String sheetId) {
        String sql = "SELECT " + String.join(", ", quoted(t.columns())) + " FROM " + q(t.name()) + " WHERE " + t.where();
        return jdbc.query(sql, (rs, i) -> {
            Object[] row = new Object[t.columns().size()];
            for (int c = 0; c < row.length; c++) {
                row[c] = rs.getObject(c + 1);
            }
            return row;
        }, sheetId);
    }

    private void write(String sheetId, Map<String, List<Object[]>> rows) {
        Schema s = schema();
        List<Table> owned = s.owned();
        for (int i = owned.size() - 1; i >= 0; i--) {
            Table t = owned.get(i);
            jdbc.update("DELETE FROM " + q(t.name()) + " WHERE " + t.where(), sheetId);
        }
        // The sheet's own row is kept and set back to how it stood.
        Table sheet = s.sheet();
        List<Object[]> sheetRows = rows.getOrDefault(sheet.name(), List.of());
        if (!sheetRows.isEmpty()) {
            Object[] row = sheetRows.get(0);
            List<String> sets = new ArrayList<>();
            List<Object> args = new ArrayList<>();
            for (int c = 0; c < sheet.columns().size(); c++) {
                String col = sheet.columns().get(c);
                if (col.equals("ID") || c >= row.length) {
                    continue;
                }
                sets.add(q(col) + " = ?");
                args.add(row[c]);
            }
            args.add(sheetId);
            jdbc.update("UPDATE " + q(sheet.name()) + " SET " + String.join(", ", sets) + " WHERE " + q("ID") + " = ?",
                    args.toArray());
        }
        for (Table t : owned) {
            List<Object[]> kept = rows.get(t.name());
            if (kept == null || kept.isEmpty()) {
                continue;
            }
            // A row kept by its primary key may since have moved to another sheet (a transfer keeps
            // its id): it is taken back in this (rolled-back) rebuild rather than inserted again.
            String sql = (t.keys().isEmpty() ? "INSERT INTO " : "MERGE INTO ") + q(t.name())
                    + " (" + String.join(", ", quoted(t.columns())) + ")"
                    + (t.keys().isEmpty() ? "" : " KEY (" + String.join(", ", quoted(t.keys())) + ")")
                    + " VALUES (" + String.join(", ", java.util.Collections.nCopies(t.columns().size(), "?")) + ")";
            jdbc.batchUpdate(sql, kept);
        }
    }

    private Schema schema() {
        Schema s = schema;
        if (s == null) {
            try (Connection c = dataSource.getConnection()) {
                s = discover(c.getMetaData());
            } catch (SQLException e) {
                throw new IllegalStateException("cannot read the schema", e);
            }
            schema = s;
        }
        return s;
    }

    private record ForeignKey(String column, String table, String refColumn) {}

    private static Schema discover(DatabaseMetaData meta) throws SQLException {
        List<String> names = new ArrayList<>();
        try (ResultSet rs = meta.getTables(null, "PUBLIC", "%", new String[] {"TABLE", "BASE TABLE"})) {
            while (rs.next()) {
                String name = rs.getString("TABLE_NAME");
                if (!NOT_SHEET_DATA.contains(name.toUpperCase())) {
                    names.add(name);
                }
            }
        }
        Map<String, List<String>> columns = new LinkedHashMap<>();
        Map<String, List<ForeignKey>> keys = new LinkedHashMap<>();
        Map<String, List<String>> primaryKeys = new LinkedHashMap<>();
        for (String name : names) {
            List<String> cols = new ArrayList<>();
            try (ResultSet rs = meta.getColumns(null, "PUBLIC", name, "%")) {
                while (rs.next()) {
                    if (!"YES".equalsIgnoreCase(rs.getString("IS_GENERATEDCOLUMN"))) {
                        cols.add(rs.getString("COLUMN_NAME"));
                    }
                }
            }
            columns.put(name, cols);
            List<String> pk = new ArrayList<>();
            try (ResultSet rs = meta.getPrimaryKeys(null, "PUBLIC", name)) {
                while (rs.next()) {
                    pk.add(rs.getString("COLUMN_NAME"));
                }
            }
            if (cols.containsAll(pk)) {
                primaryKeys.put(name, pk);
            }
            List<ForeignKey> fks = new ArrayList<>();
            try (ResultSet rs = meta.getImportedKeys(null, "PUBLIC", name)) {
                while (rs.next()) {
                    fks.add(new ForeignKey(rs.getString("FKCOLUMN_NAME"), rs.getString("PKTABLE_NAME"),
                            rs.getString("PKCOLUMN_NAME")));
                }
            }
            keys.put(name, fks);
        }
        // How each table's rows of a sheet are selected.
        Map<String, String> where = new LinkedHashMap<>();
        where.put(SHEET, q("ID") + " = ?");
        for (String name : names) {
            if (!name.equals(SHEET) && columns.get(name).contains("SHEET_ID")) {
                where.put(name, q("SHEET_ID") + " = ?");
            }
        }
        boolean grew = true;
        while (grew) {
            grew = false;
            for (String name : names) {
                if (where.containsKey(name)) {
                    continue;
                }
                for (ForeignKey fk : keys.get(name)) {
                    String parent = where.get(fk.table());
                    if (parent != null && !fk.table().equals(name)) {
                        where.put(name, q(fk.column()) + " IN (SELECT " + q(fk.refColumn()) + " FROM " + q(fk.table())
                                + " WHERE " + parent + ")");
                        grew = true;
                        break;
                    }
                }
            }
        }
        // Parents before the tables that reference them.
        Set<String> ordered = new LinkedHashSet<>();
        ordered.add(SHEET);
        boolean progress = true;
        while (progress && ordered.size() < where.size()) {
            progress = false;
            for (String name : where.keySet()) {
                if (ordered.contains(name)) {
                    continue;
                }
                boolean ready = keys.get(name).stream().allMatch(fk -> fk.table().equals(name)
                        || !where.containsKey(fk.table()) || ordered.contains(fk.table()));
                if (ready) {
                    ordered.add(name);
                    progress = true;
                }
            }
        }
        for (String name : where.keySet()) {
            ordered.add(name);
        }
        Table sheet = new Table(SHEET, where.get(SHEET), columns.get(SHEET), List.of());
        List<Table> owned = new ArrayList<>();
        for (String name : ordered) {
            if (!name.equals(SHEET)) {
                owned.add(new Table(name, where.get(name), columns.get(name), primaryKeys.getOrDefault(name, List.of())));
            }
        }
        return new Schema(sheet, owned);
    }

    private static String q(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    private static List<String> quoted(List<String> identifiers) {
        return identifiers.stream().map(SheetHistory::q).toList();
    }

    private static byte[] serialize(Map<String, List<Object[]>> rows) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(new LinkedHashMap<>(rows));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<Object[]>> deserialize(byte[] data) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(data))) {
            return (Map<String, List<Object[]>>) in.readObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
