package db.migration;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A claim keeps the terms its due-by was fixed with, so the due-by can be worked out again (when a
 * holiday is added) with those same terms.
 *
 * <p>For a claim already on a sheet they are recovered from its due-by: the weekdays after its date
 * up to its due-by, less some of the sheet's holidays among them (those that were on the sheet when
 * it was fixed). The terms in force for its person on its date are taken when they fit that range,
 * else the weekdays less every holiday now among them.
 */
public class V61__claim_terms extends BaseJavaMigration {

    private static final int START_TERMS = 14;

    @Override
    public void migrate(Context context) throws Exception {
        Connection cx = context.getConnection();
        try (Statement st = cx.createStatement()) {
            st.execute("ALTER TABLE claim ADD COLUMN terms INTEGER");
        }

        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        try (Statement st = cx.createStatement();
             ResultSet rs = st.executeQuery("SELECT sheet_id, holiday_date FROM holiday")) {
            while (rs.next()) {
                holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getDate(2).toLocalDate());
            }
        }

        record Row(long id, String sheetId, long personId, LocalDate date, LocalDate dueBy) {}
        List<Row> rows = new ArrayList<>();
        try (Statement st = cx.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, sheet_id, person_id, claim_date, due_by FROM claim")) {
            while (rs.next()) {
                rows.add(new Row(rs.getLong(1), rs.getString(2), rs.getLong(3),
                        rs.getDate(4).toLocalDate(), rs.getDate(5).toLocalDate()));
            }
        }

        try (PreparedStatement update = cx.prepareStatement("UPDATE claim SET terms = ? WHERE id = ?")) {
            for (Row r : rows) {
                Set<LocalDate> days = holidays.getOrDefault(r.sheetId(), Set.of());
                int weekdays = 0;
                int holidayWeekdays = 0;
                for (LocalDate d = r.date().plusDays(1); !d.isAfter(r.dueBy()); d = d.plusDays(1)) {
                    DayOfWeek dow = d.getDayOfWeek();
                    if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY) {
                        weekdays++;
                        if (days.contains(d)) {
                            holidayWeekdays++;
                        }
                    }
                }
                int least = Math.max(0, weekdays - holidayWeekdays);
                Integer inForce = termsInForce(cx, r.sheetId(), r.personId(), r.date());
                int terms = inForce != null && inForce >= least && inForce <= weekdays ? inForce : least;
                update.setInt(1, terms);
                update.setLong(2, r.id());
                update.addBatch();
            }
            update.executeBatch();
        }
    }

    /** The person's own terms, else their grade's on the date, else the sheet's on the date. */
    private static Integer termsInForce(Connection cx, String sheetId, long personId, LocalDate date) throws Exception {
        String grade;
        try (PreparedStatement ps = cx.prepareStatement("SELECT terms, grade FROM person WHERE id = ?")) {
            ps.setLong(1, personId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                int own = rs.getInt(1);
                if (!rs.wasNull()) {
                    return own;
                }
                grade = rs.getString(2);
            }
        }
        try (PreparedStatement ps = cx.prepareStatement(
                "SELECT grade FROM person_grade WHERE person_id = ? AND from_date <= ? ORDER BY from_date DESC LIMIT 1")) {
            ps.setLong(1, personId);
            ps.setDate(2, Date.valueOf(date));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    grade = rs.getString(1);
                }
            }
        }
        if (grade != null) {
            String v = settingOn(cx, sheetId, "terms-" + grade, date);
            if (v != null) {
                return Integer.valueOf(v);
            }
        }
        String v = settingOn(cx, sheetId, "terms", date);
        return v != null ? Integer.valueOf(v) : START_TERMS;
    }

    private static String settingOn(Connection cx, String sheetId, String key, LocalDate date) throws Exception {
        try (PreparedStatement ps = cx.prepareStatement(
                "SELECT setting_value FROM setting_value WHERE sheet_id = ? AND setting_key = ? AND from_date <= ?"
                        + " ORDER BY from_date DESC LIMIT 1")) {
            ps.setString(1, sheetId);
            ps.setString(2, key);
            ps.setDate(3, Date.valueOf(date));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }
}
