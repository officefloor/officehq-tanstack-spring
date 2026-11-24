package db.migration;

import java.sql.Connection;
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
 * Saturdays, Sundays and the sheet's holidays. Every claim already on a sheet is given its due-by
 * this way, from the terms it was fixed with and the holidays on the sheet now.
 *
 * <p>The terms a claim was fixed with are not kept: they are the first of its person's own terms, the
 * terms of their grade and the sheet's terms in force on its date, when those (moved past the
 * sheet's holidays, as due-bys were) give the due-by it has; otherwise the days from its date to its
 * due-by.
 */
public class V52__business_day_terms extends BaseJavaMigration {

    private record Setting(String key, LocalDate from, String value) {}

    private record Grade(String grade, LocalDate from) {}

    @Override
    public void migrate(Context context) throws Exception {
        Connection c = context.getConnection();

        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT sheet_id, holiday_date FROM holiday")) {
            while (rs.next()) {
                holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getObject(2, LocalDate.class));
            }
        }

        Map<String, List<Setting>> settings = new HashMap<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT sheet_id, setting_key, from_date, setting_value FROM sheet_setting"
                        + " WHERE setting_key = 'terms' OR setting_key LIKE 'terms-%'")) {
            while (rs.next()) {
                settings.computeIfAbsent(rs.getString(1), k -> new ArrayList<>())
                        .add(new Setting(rs.getString(2), rs.getObject(3, LocalDate.class), rs.getString(4)));
            }
        }

        Map<Long, Integer> ownTerms = new HashMap<>();
        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT id, terms FROM person WHERE terms IS NOT NULL")) {
            while (rs.next()) {
                ownTerms.put(rs.getLong(1), rs.getInt(2));
            }
        }

        Map<Long, List<Grade>> grades = new HashMap<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT person_id, grade, from_date FROM person_grade ORDER BY person_id, from_key")) {
            while (rs.next()) {
                grades.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                        .add(new Grade(rs.getString(2), rs.getObject(3, LocalDate.class)));
            }
        }

        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT id, sheet_id, person_id, claim_date, due_by FROM claim");
                PreparedStatement update = c.prepareStatement("UPDATE claim SET due_by = ? WHERE id = ?")) {
            while (rs.next()) {
                long id = rs.getLong(1);
                String sheetId = rs.getString(2);
                long personId = rs.getLong(3);
                LocalDate date = rs.getObject(4, LocalDate.class);
                LocalDate dueBy = rs.getObject(5, LocalDate.class);
                Set<LocalDate> days = holidays.getOrDefault(sheetId, Set.of());

                Integer own = ownTerms.get(personId);
                int inForce = own != null ? own
                        : termsFor(settings.getOrDefault(sheetId, List.of()),
                                gradeOn(grades.getOrDefault(personId, List.of()), date), date);
                LocalDate calendar = date.plusDays(inForce);
                while (days.contains(calendar)) {
                    calendar = calendar.plusDays(1);
                }
                int terms = calendar.equals(dueBy) ? inForce : (int) Math.max(0, ChronoUnit.DAYS.between(date, dueBy));

                LocalDate business = HolidayService.businessDayAfter(date, terms, days);
                if (!business.equals(dueBy)) {
                    update.setObject(1, business);
                    update.setLong(2, id);
                    update.executeUpdate();
                }
            }
        }
    }

    private static String gradeOn(List<Grade> grades, LocalDate date) {
        String best = null;
        for (Grade g : grades) {
            if (g.from() == null || !g.from().isAfter(date)) {
                best = g.grade();
            }
        }
        return best;
    }

    private static Integer inForce(List<Setting> settings, String key, LocalDate date) {
        Setting best = null;
        for (Setting s : settings) {
            if (s.key().equals(key) && !s.from().isAfter(date) && (best == null || s.from().isAfter(best.from()))) {
                best = s;
            }
        }
        return best == null || best.value() == null ? null : Integer.valueOf(best.value());
    }

    private static int termsFor(List<Setting> settings, String grade, LocalDate date) {
        Integer own = grade == null ? null : inForce(settings, "terms-" + grade, date);
        if (own != null) {
            return own;
        }
        Integer sheet = inForce(settings, "terms", date);
        return sheet != null ? sheet : 14;
    }
}
