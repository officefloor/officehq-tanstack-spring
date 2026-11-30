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
 * people with their grades and holds, claims, rates and dated settings) as every change made while
 * the sheet's today was on or before that date left them — later changes not made — with that date as
 * the sheet's today. The work runs in a transaction of its own over those rows, which is then rolled
 * back: nothing it sees is ever kept.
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

        List<Map<String, Object>> rows(String table) {
            return new ArrayList<>(tables.getOrDefault(table, Map.of()).values());
        }
    }

    /** Tables wholly replaced by their rows then (none is referred to by another table). */
    private static final List<String> BY_SHEET = List.of("CLAIM", "RATE", "DATED_SETTING");
    private static final List<String> BY_PERSON = List.of("PERSON_GRADE", "PERSON_HOLD");

    private final JdbcTemplate jdbc;

    public SheetAsOf(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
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
        return work.apply(then);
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
        for (String table : BY_PERSON) {
            jdbc.update("DELETE FROM " + table + " WHERE person_id IN (SELECT id FROM person WHERE sheet_id = ?)",
                    sheetId);
        }
        for (String table : BY_SHEET) {
            jdbc.update("DELETE FROM " + table + " WHERE sheet_id = ?", sheetId);
        }
        for (Map<String, Object> row : then.rows("SHEET")) {
            update("SHEET", row);
        }
        jdbc.update("UPDATE sheet SET today_date = ? WHERE id = ?", date, sheetId);
        // people are never removed: one added since keeps their row (and is not worked on)
        for (Map<String, Object> row : then.rows("PERSON")) {
            update("PERSON", row);
        }
        for (String table : BY_PERSON) {
            then.rows(table).forEach(row -> insert(table, row));
        }
        for (String table : BY_SHEET) {
            then.rows(table).forEach(row -> insert(table, row));
        }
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
