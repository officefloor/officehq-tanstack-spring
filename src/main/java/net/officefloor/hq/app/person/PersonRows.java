package net.officefloor.hq.app.person;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * A person's own rows — the person and their grades, terms, holds, past retirements and aliases —
 * taken as they stand, and put back later under the same id (a merge's undo brings the merged person
 * back so). Taken and put back in the caller's transaction; flush the persistence context first.
 */
@Component
public class PersonRows {

    /** The person's own tables, the person's first (put back in this order). */
    private static final List<String> TABLES = List.of("PERSON", "PERSON_GRADE", "PERSON_TERMS", "PERSON_HOLD",
            "PERSON_RETIREMENT", "PERSON_ALIAS");

    private final JdbcTemplate jdbc;

    public PersonRows(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The person's rows as they stand now, by table. */
    public byte[] take(Long personId) {
        LinkedHashMap<String, ArrayList<LinkedHashMap<String, Object>>> rows = new LinkedHashMap<>();
        for (String table : TABLES) {
            String key = "PERSON".equals(table) ? "id" : "person_id";
            ArrayList<LinkedHashMap<String, Object>> list = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList("SELECT * FROM " + table + " WHERE " + key + " = ?",
                    personId)) {
                list.add(new LinkedHashMap<>(row));
            }
            rows.put(table, list);
        }
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(rows);
            out.flush();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Put the rows taken back, the person at the given place in their sheet's list. */
    public void putBack(byte[] taken, int listPosition) {
        Map<String, List<Map<String, Object>>> rows = read(taken);
        for (String table : TABLES) {
            for (Map<String, Object> row : rows.getOrDefault(table, List.of())) {
                Map<String, Object> values = new LinkedHashMap<>(row);
                if ("PERSON".equals(table)) {
                    values.put("LIST_POSITION", listPosition);
                }
                String columns = String.join(", ", values.keySet());
                String marks = String.join(", ", values.keySet().stream().map(c -> "?").toList());
                jdbc.update("INSERT INTO " + table + " (" + columns + ") VALUES (" + marks + ")",
                        values.values().toArray());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<Map<String, Object>>> read(byte[] bytes) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            return (Map<String, List<Map<String, Object>>>) in.readObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
