package db.migration;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.holiday.HolidayService;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Terms count business days: a claim's due-by is the terms-th business day after its date, skipping
 * Saturdays, Sundays and the sheet's holidays. Every claim already on a sheet is worked out again this
 * way, with the terms it was fixed with and the holidays on the sheet now.
 *
 * <p>A claim does not keep its terms, so they are recovered from its due-by: it was its date plus its
 * terms in calendar days, moved past any holidays it fell on. Its due-by is reached from any date in
 * the run of holidays just before it (or from itself); of those, the terms in force for its person
 * on its date are taken when they are among them, else the calendar days up to its due-by.
 */
public class V55__claim_due_by_business_days extends BaseJavaMigration {

    private static final int START_TERMS = 14;

    @Override
    public void migrate(Context context) throws Exception {
        Connection cx = context.getConnection();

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

        try (PreparedStatement update = cx.prepareStatement("UPDATE claim SET due_by = ? WHERE id = ?")) {
            for (Row r : rows) {
                Set<LocalDate> days = holidays.getOrDefault(r.sheetId(), Set.of());
                int terms = recoveredTerms(cx, r.sheetId(), r.personId(), r.date(), r.dueBy(), days);
                LocalDate due = HolidayService.businessDaysAfter(days, r.date(), terms);
                if (!due.equals(r.dueBy())) {
                    update.setDate(1, Date.valueOf(due));
                    update.setLong(2, r.id());
                    update.addBatch();
                }
            }
            update.executeBatch();
        }
    }

    private static int recoveredTerms(Connection cx, String sheetId, long personId, LocalDate date,
                                      LocalDate dueBy, Set<LocalDate> holidays) throws Exception {
        int calendar = (int) Math.max(0, ChronoUnit.DAYS.between(date, dueBy));
        Integer inForce = termsInForce(cx, sheetId, personId, date);
        if (inForce != null && inForce <= calendar) {
            // Reached dueBy from date + inForce: that day is dueBy itself or a holiday in the run just before it.
            LocalDate raw = date.plusDays(inForce);
            boolean reaches = true;
            for (LocalDate d = raw; d.isBefore(dueBy); d = d.plusDays(1)) {
                if (!holidays.contains(d)) {
                    reaches = false;
                    break;
                }
            }
            if (reaches) {
                return inForce;
            }
        }
        return calendar;
    }

    /** The person's own terms, else their grade's on the date, else the sheet's on the date. */
    private static Integer termsInForce(Connection cx, String sheetId, long personId, LocalDate date) throws Exception {
        String grade = null;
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
