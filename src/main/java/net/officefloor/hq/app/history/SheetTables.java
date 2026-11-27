package net.officefloor.hq.app.history;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Every row the store keeps for a sheet, table by table, read and written back generically: the
 * {@code sheet} row itself, each table with a {@code sheet_id} column, and each table that hangs off
 * one of those by a foreign key (a person's grades and holds, a period's totals, ...). The tables are
 * found from the schema, so a table a later change adds is kept too.
 *
 * <p>Rows are kept as text column by column (null stays null); the database converts them back.
 */
@Component
public class SheetTables {

    /**
     * Tables that are never part of a sheet's kept state. The grades added to a sheet are not dated: once
     * added, a grade is the sheet's whatever date it is shown as of.
     */
    private static final Set<String> SKIPPED = Set.of("FLYWAY_SCHEMA_HISTORY", "SHEET_SNAPSHOT", "SHEET_GRADE");

    private static final String SHEET = "SHEET";

    /** A table kept for the sheet: how its rows are picked for one sheet, and its writable columns. */
    private record Table(String name, String scope, List<String> columns, String key) {
    }

    /** A foreign key: {@code child.column} refers to {@code parent.parentColumn}. */
    private record Ref(String child, String column, String parent, String parentColumn) {
    }

    /** The schema, as read once: the sheet's own columns and the kept tables, parents first. */
    private record Schema(List<String> sheetColumns, List<String> sheetResettable, List<Table> tables, List<Ref> refs) {
    }

    private final JdbcTemplate jdbc;
    private volatile Schema schema;

    public SheetTables(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    /** Every row kept for the sheet now, by table (the sheet's own row under {@code SHEET}). */
    public Map<String, List<Map<String, String>>> read(String sheetId) {
        Schema s = schema();
        Map<String, List<Map<String, String>>> rows = new LinkedHashMap<>();
        rows.put(SHEET, select("SELECT " + String.join(", ", quoted(s.sheetColumns())) + " FROM " + SHEET
                + " WHERE ID = ?", sheetId));
        for (Table t : s.tables()) {
            rows.put(t.name(), select("SELECT " + String.join(", ", quoted(t.columns())) + " FROM " + quote(t.name())
                    + " WHERE " + t.scope(), sheetId));
        }
        return rows;
    }

    /**
     * Put the sheet's rows back as given (null: as a sheet on which nothing was made yet), in the
     * caller's transaction: every row now kept for it is removed, its own row is set back, and the
     * rows given are written. The sheet's row must exist.
     */
    public void write(String sheetId, Map<String, List<Map<String, String>>> rows) {
        Schema s = schema();
        List<Table> tables = s.tables();
        for (int i = tables.size() - 1; i >= 0; i--) {
            Table t = tables.get(i);
            jdbc.update("DELETE FROM " + quote(t.name()) + " WHERE " + t.scope(), sheetId);
        }
        List<Map<String, String>> own = rows == null ? List.of() : rows.getOrDefault(SHEET, List.of());
        if (own.isEmpty()) {
            if (!s.sheetResettable().isEmpty()) {
                List<String> sets = s.sheetResettable().stream().map(c -> quote(c) + " = DEFAULT").toList();
                jdbc.update("UPDATE " + SHEET + " SET " + String.join(", ", sets) + " WHERE ID = ?", sheetId);
            }
        } else {
            Map<String, String> row = own.get(0);
            List<String> cols = s.sheetColumns().stream().filter(c -> !"ID".equals(c) && row.containsKey(c)).toList();
            if (!cols.isEmpty()) {
                List<Object> args = new ArrayList<>();
                cols.forEach(c -> args.add(row.get(c)));
                args.add(sheetId);
                jdbc.update("UPDATE " + SHEET + " SET "
                        + String.join(", ", cols.stream().map(c -> quote(c) + " = ?").toList()) + " WHERE ID = ?",
                        args.toArray());
            }
        }
        if (rows == null) {
            return;
        }
        for (Table t : tables) {
            for (Map<String, String> row : rows.getOrDefault(t.name(), List.of())) {
                List<String> cols = t.columns().stream().filter(row::containsKey).toList();
                if (cols.isEmpty()) {
                    continue;
                }
                // A row that has since moved to another sheet (a transferred person, their claims, ...)
                // keeps its key there: it is taken out of that sheet (with what hangs off it) first.
                if (t.key() != null && row.get(t.key()) != null) {
                    remove(s, t.name(), t.key(), row.get(t.key()), 0);
                }
                jdbc.update("INSERT INTO " + quote(t.name()) + " (" + String.join(", ", quoted(cols)) + ") VALUES ("
                        + String.join(", ", cols.stream().map(c -> "?").toList()) + ")",
                        cols.stream().map(row::get).toArray());
            }
        }
    }

    /** Remove the rows of the table whose column holds the value, and every row hanging off them. */
    private void remove(Schema s, String table, String column, String value, int depth) {
        if (depth > 20) {
            return;
        }
        for (Ref r : s.refs()) {
            if (!r.parent().equals(table) || (r.child().equals(table) && r.column().equals(column))) {
                continue;
            }
            List<String> held = jdbc.queryForList("SELECT " + quote(r.parentColumn()) + " FROM " + quote(table)
                    + " WHERE " + quote(column) + " = ?", String.class, value);
            for (String v : held) {
                if (v != null) {
                    remove(s, r.child(), r.column(), v, depth + 1);
                }
            }
        }
        jdbc.update("DELETE FROM " + quote(table) + " WHERE " + quote(column) + " = ?", value);
    }

    private List<Map<String, String>> select(String sql, String sheetId) {
        return jdbc.query(sql, (rs, n) -> {
            ResultSetMetaData md = rs.getMetaData();
            Map<String, String> row = new LinkedHashMap<>();
            for (int i = 1; i <= md.getColumnCount(); i++) {
                row.put(md.getColumnLabel(i).toUpperCase(Locale.ROOT), rs.getString(i));
            }
            return row;
        }, sheetId);
    }

    private Schema schema() {
        Schema s = schema;
        if (s == null) {
            s = jdbc.execute((ConnectionCallback<Schema>) SheetTables::readSchema);
            schema = s;
        }
        return s;
    }

    /** Find the kept tables, their writable columns and how each is scoped to one sheet. */
    private static Schema readSchema(Connection con) throws SQLException {
        DatabaseMetaData md = con.getMetaData();
        String schemaName = con.getSchema();
        // Writable columns (not computed), whether each is nullable or has a default.
        Map<String, List<String>> columns = new LinkedHashMap<>();
        Set<String> resettable = new LinkedHashSet<>();
        Set<String> nullable = new LinkedHashSet<>();
        try (var st = con.prepareStatement("SELECT TABLE_NAME, COLUMN_NAME, IS_GENERATED, IS_NULLABLE, COLUMN_DEFAULT"
                + " FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = ? ORDER BY TABLE_NAME, ORDINAL_POSITION")) {
            st.setString(1, schemaName);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    String table = rs.getString(1).toUpperCase(Locale.ROOT);
                    String column = rs.getString(2).toUpperCase(Locale.ROOT);
                    if ("ALWAYS".equalsIgnoreCase(rs.getString(3))) {
                        continue; // computed from the others
                    }
                    columns.computeIfAbsent(table, k -> new ArrayList<>()).add(column);
                    if ("YES".equalsIgnoreCase(rs.getString(4))) {
                        nullable.add(table + "." + column);
                    }
                    if (SHEET.equals(table) && ("YES".equalsIgnoreCase(rs.getString(4)) || rs.getString(5) != null)) {
                        resettable.add(column);
                    }
                }
            }
        }
        Set<String> tableNames = new LinkedHashSet<>();
        try (ResultSet rs = md.getTables(null, schemaName, "%", new String[] { "TABLE", "BASE TABLE" })) {
            while (rs.next()) {
                String name = rs.getString("TABLE_NAME").toUpperCase(Locale.ROOT);
                if (!SKIPPED.contains(name) && !SHEET.equals(name) && columns.containsKey(name)) {
                    tableNames.add(name);
                }
            }
        }
        // Foreign keys between the tables: child -> (fk column -> parent table . pk column).
        Map<String, List<String[]>> parents = new LinkedHashMap<>();
        for (String t : tableNames) {
            List<String[]> refs = new ArrayList<>();
            try (ResultSet rs = md.getImportedKeys(null, schemaName, t)) {
                while (rs.next()) {
                    refs.add(new String[] { rs.getString("FKCOLUMN_NAME").toUpperCase(Locale.ROOT),
                            rs.getString("PKTABLE_NAME").toUpperCase(Locale.ROOT),
                            rs.getString("PKCOLUMN_NAME").toUpperCase(Locale.ROOT) });
                }
            }
            // A required (not null) key first: a row is picked by it whichever of its optional keys is set.
            refs.sort((a, b) -> Boolean.compare(nullable.contains(t + "." + a[0]), nullable.contains(t + "." + b[0])));
            parents.put(t, refs);
        }
        // How each table's rows are picked for one sheet.
        Map<String, String> scopes = new LinkedHashMap<>();
        boolean grew = true;
        while (grew) {
            grew = false;
            for (String t : tableNames) {
                if (scopes.containsKey(t)) {
                    continue;
                }
                String scope = null;
                if (columns.get(t).contains("SHEET_ID")) {
                    scope = "SHEET_ID = ?";
                } else {
                    for (String[] ref : parents.get(t)) {
                        String parentScope = scopes.get(ref[1]);
                        if (parentScope != null) {
                            scope = quote(ref[0]) + " IN (SELECT " + quote(ref[2]) + " FROM " + quote(ref[1])
                                    + " WHERE " + parentScope + ")";
                            break;
                        }
                    }
                }
                if (scope != null) {
                    scopes.put(t, scope);
                    grew = true;
                }
            }
        }
        // Parents before children.
        List<String> ordered = new ArrayList<>();
        Set<String> placed = new LinkedHashSet<>();
        List<String> pending = new ArrayList<>(scopes.keySet());
        while (!pending.isEmpty()) {
            boolean moved = false;
            for (var it = pending.iterator(); it.hasNext();) {
                String t = it.next();
                boolean ready = parents.get(t).stream()
                        .allMatch(r -> r[1].equals(t) || !scopes.containsKey(r[1]) || placed.contains(r[1]));
                if (ready) {
                    ordered.add(t);
                    placed.add(t);
                    it.remove();
                    moved = true;
                }
            }
            if (!moved) {
                ordered.addAll(pending); // a cycle: keep the rest as found
                break;
            }
        }
        // Each table's single-column primary key (null: none, or more than one column).
        Map<String, String> keys = new LinkedHashMap<>();
        for (String t : ordered) {
            List<String> pk = new ArrayList<>();
            try (ResultSet rs = md.getPrimaryKeys(null, schemaName, t)) {
                while (rs.next()) {
                    pk.add(rs.getString("COLUMN_NAME").toUpperCase(Locale.ROOT));
                }
            }
            keys.put(t, pk.size() == 1 ? pk.get(0) : null);
        }
        List<Ref> refs = new ArrayList<>();
        parents.forEach((child, rs) -> {
            for (String[] r : rs) {
                if (tableNames.contains(r[1])) {
                    refs.add(new Ref(child, r[0], r[1], r[2]));
                }
            }
        });
        List<Table> tables = ordered.stream().map(t -> new Table(t, scopes.get(t), columns.get(t), keys.get(t))).toList();
        List<String> sheetColumns = columns.getOrDefault(SHEET, List.of("ID"));
        resettable.remove("ID");
        return new Schema(sheetColumns, List.copyOf(resettable), tables, List.copyOf(refs));
    }

    private static List<String> quoted(List<String> names) {
        return names.stream().map(SheetTables::quote).toList();
    }

    private static String quote(String name) {
        return "\"" + name.replace("\"", "\"\"") + "\"";
    }
}
