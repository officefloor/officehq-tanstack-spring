package net.officefloor.hq.app.history;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import org.h2.api.Trigger;

/**
 * Writes each insert, update and delete of a row of the table it is on to {@code row_history}: the row
 * as it then stands (by column name), or that it is gone, stamped with its sheet's today at that
 * moment. A row is known by its primary key; a row of a table with none (a person's grades, holds) by
 * its whole content, so an update of one is the old row gone and the new one there.
 */
public class RowHistoryTrigger implements Trigger {

    private String table;
    private final List<String> columns = new ArrayList<>();
    private final List<Integer> keyColumns = new ArrayList<>();
    private int sheetColumn = -1;
    private int personColumn = -1;
    private int todayColumn = -1;

    @Override
    public void init(Connection conn, String schemaName, String triggerName, String tableName, boolean before,
            int type) throws SQLException {
        this.table = tableName;
        List<String> keys = new ArrayList<>();
        try (ResultSet rs = conn.getMetaData().getPrimaryKeys(null, schemaName, tableName)) {
            while (rs.next()) {
                keys.add(rs.getString("COLUMN_NAME"));
            }
        }
        try (ResultSet rs = conn.getMetaData().getColumns(null, schemaName, tableName, null)) {
            List<Object[]> found = new ArrayList<>();
            while (rs.next()) {
                found.add(new Object[] { rs.getInt("ORDINAL_POSITION"), rs.getString("COLUMN_NAME") });
            }
            found.sort((a, b) -> Integer.compare((Integer) a[0], (Integer) b[0]));
            for (Object[] f : found) {
                columns.add((String) f[1]);
            }
        }
        for (int i = 0; i < columns.size(); i++) {
            String name = columns.get(i);
            if (keys.contains(name)) {
                keyColumns.add(i);
            }
            if ("SHEET".equals(tableName) ? "ID".equals(name) : "SHEET_ID".equals(name)) {
                sheetColumn = i;
            }
            if ("PERSON_ID".equals(name)) {
                personColumn = i;
            }
            if ("SHEET".equals(tableName) && "TODAY_DATE".equals(name)) {
                todayColumn = i;
            }
        }
    }

    @Override
    public void fire(Connection conn, Object[] oldRow, Object[] newRow) throws SQLException {
        if (oldRow != null && newRow != null) {
            String oldKey = key(oldRow);
            String newKey = key(newRow);
            if (!oldKey.equals(newKey)) {
                write(conn, oldRow, oldKey, false);
            } else if (keyColumns.isEmpty()) {
                return; // the same content: nothing moved
            }
            write(conn, newRow, newKey, true);
        } else if (newRow != null) {
            write(conn, newRow, key(newRow), true);
        } else if (oldRow != null) {
            write(conn, oldRow, key(oldRow), false);
        }
    }

    private void write(Connection conn, Object[] row, String key, boolean present) throws SQLException {
        Object[] stamp = stamp(conn, row);
        if (stamp == null) {
            return;
        }
        try (PreparedStatement st = conn.prepareStatement("INSERT INTO row_history"
                + " (sheet_id, table_name, row_key, change_day, present, row_data) VALUES (?, ?, ?, ?, ?, ?)")) {
            st.setString(1, (String) stamp[0]);
            st.setString(2, table);
            st.setString(3, key);
            st.setObject(4, stamp[1]);
            st.setBoolean(5, present);
            st.setBytes(6, present ? serialize(row) : null);
            st.executeUpdate();
        }
    }

    /** The row's sheet and that sheet's today; null when it has none. */
    private Object[] stamp(Connection conn, Object[] row) throws SQLException {
        if (todayColumn >= 0) {
            return row[todayColumn] == null ? null : new Object[] { row[sheetColumn], toDate(row[todayColumn]) };
        }
        String sql;
        Object id;
        if (sheetColumn >= 0) {
            sql = "SELECT id, today_date FROM sheet WHERE id = ?";
            id = row[sheetColumn];
        } else if (personColumn >= 0) {
            sql = "SELECT s.id, s.today_date FROM person p JOIN sheet s ON s.id = p.sheet_id WHERE p.id = ?";
            id = row[personColumn];
        } else {
            return null;
        }
        try (PreparedStatement st = conn.prepareStatement(sql)) {
            st.setObject(1, id);
            try (ResultSet rs = st.executeQuery()) {
                return rs.next() ? new Object[] { rs.getString(1), rs.getObject(2, LocalDate.class) } : null;
            }
        }
    }

    private static LocalDate toDate(Object value) {
        return value instanceof Date d ? d.toLocalDate() : (LocalDate) value;
    }

    /** The row's key: its primary key's values, or its whole content when it has none. */
    private String key(Object[] row) {
        StringBuilder key = new StringBuilder();
        if (keyColumns.isEmpty()) {
            for (Object value : row) {
                key.append(Objects.toString(value)).append('\u0001');
            }
        } else {
            for (int i : keyColumns) {
                key.append(Objects.toString(row[i])).append('\u0001');
            }
        }
        return key.toString();
    }

    private byte[] serialize(Object[] row) {
        LinkedHashMap<String, Object> byName = new LinkedHashMap<>();
        for (int i = 0; i < columns.size(); i++) {
            byName.put(columns.get(i), row[i]);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(byName);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }
}
