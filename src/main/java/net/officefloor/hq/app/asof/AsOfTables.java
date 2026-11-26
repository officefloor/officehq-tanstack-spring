package net.officefloor.hq.app.asof;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every row a sheet keeps, table by table. The tables are found from the schema itself, so a table
 * a later change adds is kept with no change here: a table with a {@code sheet_id} column keeps its
 * rows for the sheet, one without keeps the rows that refer to a row of a table that has one.
 * <p>
 * {@link #dump} takes the rows as they stand (as JSON); {@link #restore} builds a scratch database
 * holding only those rows, with the sheet's today set to a given date, for the as-of view to read.
 */
@Component
public class AsOfTables {

    /** Tables never kept: the schema's own, and the history itself. */
    private static final Set<String> NOT_KEPT = Set.of("FLYWAY_SCHEMA_HISTORY", "SHEET_HISTORY");

    private static final TypeReference<LinkedHashMap<String, List<LinkedHashMap<String, String>>>> ROWS =
            new TypeReference<>() {};

    /** A kept table: its name, its stored columns, and the query for one sheet's rows of it. */
    private record Table(String name, List<String> columns, String select) {}

    private final JdbcTemplate jdbc;
    private final JsonMapper json = JsonMapper.builder().build();
    private volatile List<Table> tables;
    private volatile List<String> schema;

    public AsOfTables(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The sheet's rows as they stand now (in the calling transaction), as JSON. */
    public String dump(String sheetId) {
        Map<String, List<Map<String, String>>> out = new LinkedHashMap<>();
        for (Table t : tables()) {
            List<Map<String, String>> rows = jdbc.query(t.select(), (rs, i) -> {
                Map<String, String> row = new LinkedHashMap<>();
                for (String c : t.columns()) {
                    row.put(c, rs.getString(c));
                }
                return row;
            }, sheetId);
            if (!rows.isEmpty()) {
                out.put(t.name(), rows);
            }
        }
        return json.writeValueAsString(out);
    }

    /** The rows of a sheet before anything was made on it: the sheet row alone, as it was made. */
    public String empty(String sheetId) {
        Map<String, List<Map<String, String>>> out = new LinkedHashMap<>();
        out.put("SHEET", jdbc.query("SELECT ID, CREATED_BY, CREATED_AT FROM SHEET WHERE ID = ?", (rs, i) -> {
            Map<String, String> row = new LinkedHashMap<>();
            row.put("ID", rs.getString("ID"));
            row.put("CREATED_BY", rs.getString("CREATED_BY"));
            row.put("CREATED_AT", rs.getString("CREATED_AT"));
            return row;
        }, sheetId));
        return json.writeValueAsString(out);
    }

    /**
     * A scratch database holding only {@code rows} (from {@link #dump} or {@link #empty}), with the
     * sheet's today set to {@code today} and its parent sheet as it stands now: the parent is not
     * dated, and its rows (and its own parents', up the line) are copied in as they stand now, so
     * what the sheet takes from its parents (their rates) reads as it does now; except that a sheet
     * that had no parent as it stood (before one was set, or as it was made) takes nothing from one.
     * It lasts until it is closed.
     */
    public Scratch restore(String rows, String sheetId, LocalDate today) {
        List<String> ddl = schema();
        String parent = jdbc.query("SELECT PARENT_ID FROM SHEET WHERE ID = ?",
                rs -> rs.next() ? rs.getString(1) : null, sheetId);
        List<Map<String, List<LinkedHashMap<String, String>>>> all = new ArrayList<>();
        LinkedHashMap<String, List<LinkedHashMap<String, String>>> own = json.readValue(rows, ROWS);
        all.add(own);
        // A sheet that had no parent as it stood took nothing from one: no parent's rows are copied.
        boolean hadParent = own.getOrDefault("SHEET", List.of()).stream()
                .anyMatch(r -> r.get("PARENT_ID") != null);
        // Then the sheet it was cloned from (and that sheet's parents and source, and so on), whose
        // rates it takes too, also as they stand now.
        List<String> seen = new ArrayList<>(List.of(sheetId));
        String base = sheetId;
        while (base != null) {
            for (String at = base.equals(sheetId) ? (hadParent ? parent : null) : parentOf(base);
                 at != null && !seen.contains(at); at = parentOf(at)) {
                seen.add(at);
                all.add(json.readValue(dump(at), ROWS));
            }
            String source = jdbc.query("SELECT CLONED_FROM FROM SHEET WHERE ID = ?",
                    rs -> rs.next() ? rs.getString(1) : null, base);
            if (source == null || seen.contains(source)) break;
            seen.add(source);
            all.add(json.readValue(dump(source), ROWS));
            base = source;
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:asof_" + UUID.randomUUID().toString().replace("-", ""), "sa", "");
        Connection keeper = null;
        try {
            keeper = ds.getConnection();
            try (Statement st = keeper.createStatement()) {
                for (String sql : ddl) {
                    st.execute(sql);
                }
                st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            }
            boolean ownRows = true;
            for (Map<String, List<LinkedHashMap<String, String>>> data : all) {
                for (Map.Entry<String, List<LinkedHashMap<String, String>>> e : data.entrySet()) {
                    for (Map<String, String> row : e.getValue()) {
                        List<String> cols = new ArrayList<>(row.keySet());
                        String sql = "INSERT INTO " + quote(e.getKey()) + " ("
                                + String.join(", ", cols.stream().map(AsOfTables::quote).toList()) + ") VALUES ("
                                + String.join(", ", cols.stream().map(c -> "?").toList()) + ")";
                        try (PreparedStatement ps = keeper.prepareStatement(sql)) {
                            for (int i = 0; i < cols.size(); i++) {
                                ps.setString(i + 1, row.get(cols.get(i)));
                            }
                            try {
                                ps.executeUpdate();
                            } catch (SQLException dup) {
                                // A parent's row the sheet already holds as it stood (moved since): the sheet's stands.
                                if (ownRows || !"23505".equals(dup.getSQLState())) throw dup;
                            }
                        }
                    }
                }
                ownRows = false;
            }
            try (PreparedStatement ps = keeper.prepareStatement("UPDATE SHEET SET TODAY = ?, PARENT_ID = ? WHERE ID = ?")) {
                ps.setObject(1, today);
                ps.setString(2, parent);
                ps.setString(3, sheetId);
                ps.executeUpdate();
            }
            return new Scratch(ds, keeper);
        } catch (SQLException e) {
            if (keeper != null) {
                new Scratch(ds, keeper).close();
            }
            throw new IllegalStateException("Could not build the as-of view of sheet " + sheetId, e);
        }
    }

    private String parentOf(String sheetId) {
        return jdbc.query("SELECT PARENT_ID FROM SHEET WHERE ID = ?", rs -> rs.next() ? rs.getString(1) : null, sheetId);
    }

    private static String quote(String name) {
        return '"' + name.replace("\"", "\"\"") + '"';
    }

    /** The schema's statements (no data), as the main database has it after its migrations. */
    private List<String> schema() {
        List<String> s = schema;
        if (s == null) {
            s = jdbc.queryForList("SCRIPT NODATA", String.class).stream()
                    .map(String::strip)
                    .filter(sql -> !sql.isEmpty() && !sql.startsWith("--"))
                    // Database-wide settings (its close delay among them) are not the scratch's to take.
                    .filter(sql -> !sql.toUpperCase(Locale.ROOT).startsWith("SET "))
                    .filter(sql -> !sql.toUpperCase(Locale.ROOT).startsWith("CREATE USER"))
                    .toList();
            schema = s;
        }
        return s;
    }

    private List<Table> tables() {
        List<Table> t = tables;
        if (t == null) {
            t = jdbc.execute((ConnectionCallback<List<Table>>) AsOfTables::discover);
            tables = t;
        }
        return t;
    }

    private static List<Table> discover(Connection con) throws SQLException {
        DatabaseMetaData md = con.getMetaData();
        Map<String, List<String>> columns = new LinkedHashMap<>();
        try (ResultSet rs = md.getTables(null, "PUBLIC", "%", null)) {
            while (rs.next()) {
                String type = rs.getString("TABLE_TYPE");
                String name = rs.getString("TABLE_NAME");
                if (type != null && type.toUpperCase(Locale.ROOT).contains("TABLE")
                        && !type.toUpperCase(Locale.ROOT).contains("SYSTEM") && !NOT_KEPT.contains(name)) {
                    columns.put(name, new ArrayList<>());
                }
            }
        }
        for (Map.Entry<String, List<String>> e : columns.entrySet()) {
            try (ResultSet rs = md.getColumns(null, "PUBLIC", e.getKey(), "%")) {
                while (rs.next()) {
                    if (!"YES".equalsIgnoreCase(rs.getString("IS_GENERATEDCOLUMN"))) {
                        e.getValue().add(rs.getString("COLUMN_NAME"));
                    }
                }
            }
        }
        List<Table> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : columns.entrySet()) {
            String name = e.getKey();
            List<String> cols = e.getValue();
            String list = String.join(", ", cols.stream().map(AsOfTables::quote).toList());
            String from = "SELECT " + list + " FROM " + quote(name);
            String order = " ORDER BY " + quote(cols.get(0));
            if (name.equals("SHEET")) {
                out.add(new Table(name, cols, from + " WHERE \"ID\" = ?"));
            } else if (cols.contains("SHEET_ID")) {
                out.add(new Table(name, cols, from + " WHERE \"SHEET_ID\" = ?" + order));
            } else {
                // Kept through a row it refers to, on a table kept by its sheet: through any of its
                // references (one may be blank, as a pool member is a person or a pool).
                List<String> refs = new ArrayList<>();
                try (ResultSet rs = md.getImportedKeys(null, "PUBLIC", name)) {
                    while (rs.next()) {
                        String parent = rs.getString("PKTABLE_NAME");
                        List<String> parentCols = columns.get(parent);
                        if (parentCols != null && parentCols.contains("SHEET_ID")) {
                            refs.add(quote(rs.getString("FKCOLUMN_NAME")) + " IN (SELECT "
                                    + quote(rs.getString("PKCOLUMN_NAME")) + " FROM " + quote(parent)
                                    + " WHERE \"SHEET_ID\" = ?1)");
                        }
                    }
                }
                if (!refs.isEmpty()) {
                    out.add(new Table(name, cols, from + " WHERE " + String.join(" OR ", refs) + order));
                }
            }
        }
        return List.copyOf(out);
    }
}
