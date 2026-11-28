package net.officefloor.hq.app.person;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * A person's own stored rows (the person and their grades, terms, holds, retirements and aliases),
 * dumped as JSON and put back exactly, ids included: how a merged person is brought back when the
 * merge is undone.
 */
@Component
public class PersonRows {

    /** The person's table first, then the tables that refer to it. */
    private static final List<String> TABLES = List.of("person", "person_grade", "person_terms", "person_hold",
            "person_retirement", "person_alias");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, List<Map<String, String>>>> DUMP = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private volatile Map<String, List<String>> writable;

    public PersonRows(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    /** Every row the person holds now, as JSON. */
    public String dump(Long personId) {
        Map<String, List<Map<String, String>>> dump = new LinkedHashMap<>();
        for (String t : TABLES) {
            String where = t.equals("person") ? "id = ?" : "person_id = ?";
            dump.put(t, jdbc.query("SELECT * FROM " + t + " WHERE " + where, (rs, n) -> {
                Map<String, String> row = new LinkedHashMap<>();
                int count = rs.getMetaData().getColumnCount();
                for (int c = 1; c <= count; c++) {
                    row.put(rs.getMetaData().getColumnLabel(c).toUpperCase(), rs.getString(c));
                }
                return row;
            }, personId));
        }
        return JSON.writeValueAsString(dump);
    }

    /** Put back the rows of a dump, ids included (the person must not be stored now). */
    public void restore(String dumped) {
        Map<String, List<Map<String, String>>> dump = JSON.readValue(dumped, DUMP);
        for (String t : TABLES) {
            List<Map<String, String>> rows = dump.getOrDefault(t, List.of());
            if (rows.isEmpty()) {
                continue;
            }
            List<String> columns = writable().get(t.toUpperCase());
            String sql = "INSERT INTO " + t + " (" + String.join(", ", columns) + ") VALUES ("
                    + columns.stream().map(c -> "?").collect(Collectors.joining(", ")) + ")";
            List<Object[]> args = new ArrayList<>();
            for (Map<String, String> row : rows) {
                args.add(columns.stream().map(row::get).toArray());
            }
            jdbc.batchUpdate(sql, args);
        }
    }

    /** The columns of each table a row can be written to (not those worked out by the store). */
    private Map<String, List<String>> writable() {
        Map<String, List<String>> w = writable;
        if (w == null) {
            Map<String, List<String>> found = new LinkedHashMap<>();
            jdbc.query("SELECT TABLE_NAME, COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = 'PUBLIC'"
                    + " AND IS_GENERATED = 'NEVER' ORDER BY TABLE_NAME, ORDINAL_POSITION",
                    rs -> {
                        found.computeIfAbsent(rs.getString(1).toUpperCase(), k -> new ArrayList<>())
                                .add(rs.getString(2).toUpperCase());
                    });
            writable = w = found;
        }
        return w;
    }
}
