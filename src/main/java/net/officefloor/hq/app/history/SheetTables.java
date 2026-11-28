package net.officefloor.hq.app.history;

import java.time.LocalDate;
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
 * Every row the store keeps for one sheet, across all its tables: dumped as JSON (table to rows, each
 * row its columns' values as text) and put back in place of the rows the sheet holds now.
 *
 * <p>Putting rows back is only ever done inside a transaction that is rolled back (see
 * {@link AsOfFilter}): the sheet's live rows are never lost.
 */
@Component
public class SheetTables {

    /** How a table's rows are picked for a sheet. */
    private record Table(String name, String where) {
    }

    private static final String BY_SHEET = "sheet_id = ?";
    private static final String BY_PERSON = "person_id IN (SELECT id FROM person WHERE sheet_id = ?)";
    private static final String BY_PERIOD = "period_id IN (SELECT id FROM period WHERE sheet_id = ?)";

    /** Every table kept per sheet (but the sheet row itself), each before the tables it refers to. */
    private static final List<Table> TABLES = List.of(
            new Table("period_person_total", BY_PERIOD),
            new Table("period_person_carried", BY_PERIOD),
            new Table("period_person_opening", BY_PERIOD),
            new Table("period_pool_cut", BY_PERIOD),
            new Table("crew_member", BY_SHEET),
            new Table("crew", BY_SHEET),
            new Table("pool_member", BY_SHEET),
            new Table("person_patron", BY_PERSON),
            new Table("person_grade", BY_PERSON),
            new Table("person_terms", BY_PERSON),
            new Table("person_hold", BY_PERSON),
            new Table("person_retirement", BY_PERSON),
            new Table("person_alias", BY_PERSON),
            new Table("person_watch", BY_PERSON),
            new Table("person_snapshot", BY_SHEET),
            new Table("person_merge", BY_SHEET),
            new Table("retired_grade", BY_SHEET),
            new Table("plan_change", BY_SHEET),
            new Table("plan_pause", BY_SHEET),
            new Table("plan_date", BY_SHEET),
            new Table("plan", BY_SHEET),
            new Table("claim_log", BY_SHEET),
            new Table("claim_comment", BY_SHEET),
            new Table("claim_line", BY_SHEET),
            new Table("claim_share", BY_SHEET),
            new Table("statement", BY_SHEET),
            new Table("claim", BY_SHEET),
            new Table("sheet_tag", BY_SHEET),
            new Table("person", BY_SHEET),
            new Table("period", BY_SHEET),
            new Table("rate_version", BY_SHEET),
            new Table("rate", BY_SHEET),
            new Table("policy_version", BY_SHEET),
            new Table("sheet_setting", BY_SHEET),
            new Table("claim_sequence", BY_SHEET),
            new Table("delegation", BY_SHEET),
            new Table("holiday", BY_SHEET),
            new Table("void_reason", BY_SHEET),
            new Table("claim_template", BY_SHEET),
            new Table("pool", BY_SHEET),
            new Table("sheet_role", BY_SHEET));

    private static final String SHEET = "sheet";

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, List<Map<String, String>>>> DUMP = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private volatile Map<String, List<String>> writable;

    public SheetTables(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    /** Within the caller's transaction (to be rolled back): only the sheet's today moves to the date. */
    public void moveToday(String sheetId, LocalDate today) {
        jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", today, sheetId);
    }

    /** Every row the sheet holds now, as JSON. */
    public String dump(String sheetId) {
        Map<String, List<Map<String, String>>> dump = new LinkedHashMap<>();
        dump.put(SHEET, rows("SELECT * FROM sheet WHERE id = ?", sheetId));
        for (Table t : TABLES) {
            dump.put(t.name(), rows("SELECT * FROM " + t.name() + " WHERE " + t.where(), sheetId));
        }
        return JSON.writeValueAsString(dump);
    }

    /**
     * Replace every row the sheet holds now with those of a dump (none: an empty sheet, as it was
     * before anything was made on it), the sheet's today being the given date. Within the caller's
     * transaction, which must be rolled back.
     */
    public void restore(String sheetId, String dumped, LocalDate today) {
        Map<String, List<Map<String, String>>> dump = dumped == null ? Map.of() : JSON.readValue(dumped, DUMP);
        for (Table t : TABLES) {
            jdbc.update("DELETE FROM " + t.name() + " WHERE " + t.where(), sheetId);
        }
        Map<String, String> sheet = dump.getOrDefault(SHEET, List.of()).stream().findFirst()
                .map(r -> upper(r)).orElse(Map.of());
        jdbc.update("UPDATE sheet SET today = ?, last_claim_number = ?, policy_date = ?, period_numbering_from = ?,"
                + " archived = ?, last_settle_batch = ? WHERE id = ?", today,
                sheet.getOrDefault("LAST_CLAIM_NUMBER", "0"), sheet.get("POLICY_DATE"),
                sheet.get("PERIOD_NUMBERING_FROM"), sheet.getOrDefault("ARCHIVED", "FALSE"),
                sheet.getOrDefault("LAST_SETTLE_BATCH", "0"), sheetId);
        for (int i = TABLES.size() - 1; i >= 0; i--) {
            String table = TABLES.get(i).name();
            List<Map<String, String>> rows = dump.getOrDefault(table, List.of());
            if (rows.isEmpty()) {
                continue;
            }
            List<String> columns = writable().get(table.toUpperCase());
            String sql = "INSERT INTO " + table + " (" + String.join(", ", columns) + ") VALUES ("
                    + columns.stream().map(c -> "?").collect(Collectors.joining(", ")) + ")";
            List<Object[]> args = new ArrayList<>();
            for (Map<String, String> row : rows) {
                Map<String, String> r = upper(row);
                args.add(columns.stream().map(r::get).toArray());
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

    private List<Map<String, String>> rows(String sql, String sheetId) {
        return jdbc.query(sql, (rs, n) -> {
            Map<String, String> row = new LinkedHashMap<>();
            int count = rs.getMetaData().getColumnCount();
            for (int c = 1; c <= count; c++) {
                row.put(rs.getMetaData().getColumnLabel(c).toUpperCase(), rs.getString(c));
            }
            return row;
        }, sheetId);
    }

    private static Map<String, String> upper(Map<String, String> row) {
        Map<String, String> r = new LinkedHashMap<>();
        row.forEach((k, v) -> r.put(k.toUpperCase(), v));
        return r;
    }
}
