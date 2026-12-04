package net.officefloor.hq.app.history;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import org.h2.api.Trigger;

/**
 * The row trigger that writes the change journal (see V47__change_journal.sql): after every insert,
 * update or delete on a journalled table it records the row before and after, the sheet it belongs
 * to and the sheet's today then. It runs inside the change's own transaction, so a change that is
 * rolled back leaves no journal line.
 */
public class ChangeJournalTrigger implements Trigger {

    private String table;
    private List<String> columns;

    @Override
    public void init(Connection conn, String schemaName, String triggerName, String tableName, boolean before,
            int type) throws SQLException {
        this.table = tableName.toUpperCase();
        this.columns = JournalRows.columns(conn, this.table);
    }

    @Override
    public void fire(Connection conn, Object[] oldRow, Object[] newRow) throws SQLException {
        Object[] row = newRow != null ? newRow : oldRow;
        String sheetId = sheetOf(conn, row);
        if (sheetId == null) {
            return;
        }
        LocalDate madeOn = todayOf(conn, sheetId, row);
        if (madeOn == null) {
            return;
        }
        try (PreparedStatement insert = conn.prepareStatement(
                "INSERT INTO change_journal (sheet_id, table_name, made_on, old_row, new_row) VALUES (?, ?, ?, ?, ?)")) {
            insert.setString(1, sheetId);
            insert.setString(2, table);
            insert.setObject(3, madeOn);
            insert.setBytes(4, JournalRows.write(oldRow));
            insert.setBytes(5, JournalRows.write(newRow));
            insert.executeUpdate();
        }
    }

    /** The sheet the row belongs to: its own id for a sheet, its sheet_id, or its person's or period's sheet. */
    private String sheetOf(Connection conn, Object[] row) throws SQLException {
        if (table.equals("SHEET")) {
            return value(row, "ID") instanceof String id ? id : null;
        }
        if (columns.contains("SHEET_ID")) {
            return value(row, "SHEET_ID") instanceof String id ? id : null;
        }
        if (columns.contains("PERSON_ID")) {
            return lookup(conn, "SELECT sheet_id FROM person WHERE id = ?", value(row, "PERSON_ID"));
        }
        if (columns.contains("PERIOD_ID")) {
            return lookup(conn, "SELECT sheet_id FROM period WHERE id = ?", value(row, "PERIOD_ID"));
        }
        return null;
    }

    /** The sheet's today as the change is made: for a change to the sheet row itself, its today after the change. */
    private LocalDate todayOf(Connection conn, String sheetId, Object[] row) throws SQLException {
        if (table.equals("SHEET")) {
            return toDate(value(row, "TODAY"));
        }
        try (PreparedStatement q = conn.prepareStatement("SELECT today FROM sheet WHERE id = ?")) {
            q.setString(1, sheetId);
            try (ResultSet rs = q.executeQuery()) {
                return rs.next() ? rs.getObject(1, LocalDate.class) : null;
            }
        }
    }

    private Object value(Object[] row, String column) {
        int i = columns.indexOf(column);
        return i < 0 || i >= row.length ? null : row[i];
    }

    private static String lookup(Connection conn, String sql, Object id) throws SQLException {
        if (id == null) {
            return null;
        }
        try (PreparedStatement q = conn.prepareStatement(sql)) {
            q.setObject(1, id);
            try (ResultSet rs = q.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private static LocalDate toDate(Object value) {
        if (value instanceof LocalDate d) {
            return d;
        }
        if (value instanceof Date d) {
            return d.toLocalDate();
        }
        return null;
    }

    @Override
    public void close() {
    }

    @Override
    public void remove() {
    }
}
