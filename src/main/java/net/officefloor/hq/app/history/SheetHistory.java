package net.officefloor.hq.app.history;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A sheet as it stood at the end of a date, rebuilt from the change journal: every change made
 * while the sheet's today was on or before that date counts, every later change does not.
 */
@Service
public class SheetHistory {

    /** The rows that existed as of the date: the people and the claims (by id). */
    public record AsOf(LocalDate date, Set<Long> people, Set<Long> claims) {
    }

    /** A journalled table and the columns that identify its rows (none: the whole row does). */
    private record Table(String name, List<String> key) {
    }

    private static final Table SHEET = new Table("SHEET", List.of("ID"));
    private static final Table PERSON = new Table("PERSON", List.of("ID"));
    private static final Table CLAIM = new Table("CLAIM", List.of("ID"));
    private static final Table PERIOD = new Table("PERIOD", List.of("ID"));
    private static final Table RATE = new Table("RATE", List.of("ID"));
    private static final Table SETTING = new Table("SHEET_SETTING", List.of());
    private static final Table GRADE = new Table("PERSON_GRADE", List.of());
    private static final Table HOLD = new Table("PERSON_HOLD", List.of("PERSON_ID", "POSITION"));
    private static final Table PERIOD_TOTAL = new Table("PERIOD_PERSON_TOTAL", List.of("PERIOD_ID", "PERSON_ID"));

    private static final List<Table> TABLES = List.of(SHEET, PERSON, CLAIM, PERIOD, RATE, SETTING, GRADE, HOLD,
            PERIOD_TOTAL);

    private final JdbcTemplate jdbc;

    public SheetHistory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Put the sheet's stored rows back as they stood at the end of {@code date}, with that date as
     * the sheet's today, within the current transaction. Only for a transaction that is then rolled
     * back: the figures read in it are the figures as of the date. A person or claim added later is
     * left as it is; the returned {@link AsOf} says which existed then.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AsOf restore(String sheetId, LocalDate date) {
        Map<String, List<String>> columns = new LinkedHashMap<>();
        for (Table t : TABLES) {
            columns.put(t.name(), jdbc.execute((ConnectionCallback<List<String>>) c -> JournalRows.columns(c, t.name())));
        }
        Map<String, List<Object[]>> rows = replay(sheetId, date, columns);

        // Rows nothing else refers to are replaced outright.
        jdbc.update("DELETE FROM period_person_total WHERE period_id IN (SELECT id FROM period WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM person_hold WHERE person_id IN (SELECT id FROM person WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM person_grade WHERE person_id IN (SELECT id FROM person WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM sheet_setting WHERE sheet_id = ?", sheetId);
        jdbc.update("DELETE FROM rate WHERE sheet_id = ?", sheetId);

        // Rows others refer to are put back in place.
        for (Table t : List.of(SHEET, PERSON, CLAIM, PERIOD)) {
            for (Object[] row : rows.get(t.name())) {
                merge(t, columns.get(t.name()), row);
            }
        }
        Set<Long> periods = ids(rows.get(PERIOD.name()), columns.get(PERIOD.name()));
        for (Long id : jdbc.queryForList("SELECT id FROM period WHERE sheet_id = ?", Long.class, sheetId)) {
            if (!periods.contains(id)) {
                jdbc.update("DELETE FROM period WHERE id = ?", id);
            }
        }
        for (Table t : List.of(RATE, SETTING, GRADE, HOLD, PERIOD_TOTAL)) {
            for (Object[] row : rows.get(t.name())) {
                insert(t, columns.get(t.name()), row);
            }
        }
        jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", date, sheetId);
        return new AsOf(date, ids(rows.get(PERSON.name()), columns.get(PERSON.name())),
                ids(rows.get(CLAIM.name()), columns.get(CLAIM.name())));
    }

    /** Each table's rows for the sheet after the journal's changes made on or before the date, in order. */
    private Map<String, List<Object[]>> replay(String sheetId, LocalDate date, Map<String, List<String>> columns) {
        Map<String, List<Object[]>> rows = new LinkedHashMap<>();
        for (Table t : TABLES) {
            rows.put(t.name(), new ArrayList<>());
        }
        Map<String, Table> byName = TABLES.stream().collect(Collectors.toMap(Table::name, t -> t));
        jdbc.query("SELECT table_name, old_row, new_row FROM change_journal WHERE sheet_id = ? AND made_on <= ? ORDER BY id",
                rs -> {
                    Table t = byName.get(rs.getString(1));
                    if (t == null) {
                        return;
                    }
                    apply(rows.get(t.name()), t, columns.get(t.name()), JournalRows.read(rs.getBytes(2)),
                            JournalRows.read(rs.getBytes(3)));
                }, sheetId, date);
        return rows;
    }

    /** Apply one journalled change: an insert adds the row, a delete removes it, an update replaces it (or adds it, when the row it changed came later). */
    private static void apply(List<Object[]> rows, Table t, List<String> columns, Object[] before, Object[] after) {
        int at = -1;
        if (before != null) {
            List<Object> key = key(t, columns, before);
            for (int i = 0; i < rows.size(); i++) {
                if (key(t, columns, rows.get(i)).equals(key)) {
                    at = i;
                    break;
                }
            }
        }
        if (after == null) {
            if (at >= 0) {
                rows.remove(at);
            }
        } else if (at >= 0) {
            rows.set(at, after);
        } else {
            rows.add(after);
        }
    }

    private static List<Object> key(Table t, List<String> columns, Object[] row) {
        if (t.key().isEmpty()) {
            return Arrays.asList(row);
        }
        List<Object> key = new ArrayList<>();
        for (String c : t.key()) {
            key.add(row[columns.indexOf(c)]);
        }
        return key;
    }

    private void merge(Table t, List<String> columns, Object[] row) {
        jdbc.update("MERGE INTO " + t.name() + " (" + String.join(", ", columns) + ") KEY ("
                + String.join(", ", t.key()) + ") VALUES (" + placeholders(columns.size()) + ")", row);
    }

    private void insert(Table t, List<String> columns, Object[] row) {
        jdbc.update("INSERT INTO " + t.name() + " (" + String.join(", ", columns) + ") VALUES ("
                + placeholders(columns.size()) + ")", row);
    }

    private static String placeholders(int n) {
        return String.join(", ", Collections.nCopies(n, "?"));
    }

    private static Set<Long> ids(List<Object[]> rows, List<String> columns) {
        int id = columns.indexOf("ID");
        Set<Long> ids = new HashSet<>();
        for (Object[] row : rows) {
            ids.add(((Number) row[id]).longValue());
        }
        return ids;
    }
}
