package db.migration;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.holiday.HolidayService;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Terms count business days: a claim's due-by is the terms-th business day after its date, skipping
 * Saturdays, Sundays and the sheet's holidays. Every claim already stored is re-fixed this way, with
 * the terms it was fixed with and the holidays on the sheet now.
 * <p>
 * The terms a stored claim was fixed with are recovered from its due-by: its date plus the terms in
 * calendar days, moved past any holidays it fell on. When that move leaves more than one possible
 * terms, the one the settings give (the person's own terms, else their grade's in force on the
 * claim's date, else the sheet's) is taken when it is among them, else the plain day count.
 */
public class V54__business_day_terms extends BaseJavaMigration {

    private static final int START_TERMS = 14;

    @Override
    public void migrate(Context context) throws Exception {
        var conn = context.getConnection();
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        try (Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT sheet_id, holiday_date FROM holiday")) {
            while (rs.next()) {
                holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getDate(2).toLocalDate());
            }
        }
        try (Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT c.id, c.sheet_id, c.person_id, c.claim_date, c.due_by, p.terms"
                        + " FROM claim c LEFT JOIN person p ON p.id = c.person_id");
                PreparedStatement update = conn.prepareStatement("UPDATE claim SET due_by = ? WHERE id = ?")) {
            while (rs.next()) {
                long id = rs.getLong(1);
                String sheetId = rs.getString(2);
                long personId = rs.getLong(3);
                LocalDate date = rs.getDate(4).toLocalDate();
                LocalDate dueBy = rs.getDate(5).toLocalDate();
                int ownTerms = rs.getInt(6);
                Integer personTerms = rs.wasNull() ? null : ownTerms;
                Set<LocalDate> off = holidays.getOrDefault(sheetId, Set.of());

                int days = (int) Math.max(0, ChronoUnit.DAYS.between(date, dueBy));
                Integer expected = personTerms != null ? personTerms : settingsTerms(conn, sheetId, personId, date);
                int terms = days;
                if (expected != null && expected < days) {
                    // the calendar date it would have fallen on, moved past holidays to the due-by
                    boolean movedThere = true;
                    for (LocalDate d = date.plusDays(expected); d.isBefore(dueBy); d = d.plusDays(1)) {
                        if (!off.contains(d)) {
                            movedThere = false;
                            break;
                        }
                    }
                    if (movedThere) {
                        terms = expected;
                    }
                }
                update.setDate(1, Date.valueOf(HolidayService.businessDaysAfter(date, terms, off)));
                update.setLong(2, id);
                update.executeUpdate();
            }
        }
    }

    /** The terms the settings give on the date: the person's grade's own then, else the sheet's. */
    private static Integer settingsTerms(java.sql.Connection conn, String sheetId, long personId, LocalDate date)
            throws Exception {
        String grade = null;
        try (PreparedStatement ps = conn.prepareStatement("SELECT grade FROM person_grade WHERE person_id = ?"
                + " AND (from_date IS NULL OR from_date <= ?) ORDER BY from_date DESC NULLS LAST LIMIT 1")) {
            ps.setLong(1, personId);
            ps.setDate(2, Date.valueOf(date));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    grade = rs.getString(1);
                }
            }
        }
        if (grade != null) {
            Integer own = dated(conn, sheetId, "terms-" + grade, date);
            if (own != null) {
                return own;
            }
        }
        Integer sheet = dated(conn, sheetId, "terms", date);
        return sheet != null ? sheet : START_TERMS;
    }

    /** The whole-number value of a dated setting in force on the date; null when none or blank. */
    private static Integer dated(java.sql.Connection conn, String sheetId, String key, LocalDate date)
            throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT setting_value FROM dated_setting"
                + " WHERE sheet_id = ? AND setting_key = ? AND from_date <= ? ORDER BY from_date DESC LIMIT 1")) {
            ps.setString(1, sheetId);
            ps.setString(2, key);
            ps.setDate(3, Date.valueOf(date));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getString(1) != null) {
                    return Integer.valueOf(rs.getString(1).trim());
                }
            }
        }
        return null;
    }
}
