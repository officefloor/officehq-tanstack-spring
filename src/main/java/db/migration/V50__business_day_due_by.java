package db.migration;

import java.sql.Connection;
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
import net.officefloor.hq.app.holiday.BusinessDays;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Terms count business days. Every claim already held has its due-by worked out again: the terms-th
 * business day after its date, skipping weekends and the holidays on its sheet now. The terms are those
 * it was fixed with: the days from its date to its due-by, less the run of holidays just before the
 * due-by that the due-by was moved past.
 */
public class V50__business_day_due_by extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection db = context.getConnection();
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        try (Statement s = db.createStatement();
                ResultSet rs = s.executeQuery("SELECT sheet_id, holiday_date FROM holiday")) {
            while (rs.next()) {
                holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getDate(2).toLocalDate());
            }
        }
        try (Statement s = db.createStatement();
                ResultSet rs = s.executeQuery(
                        "SELECT id, sheet_id, claim_date, due_by FROM claim WHERE due_by IS NOT NULL");
                PreparedStatement update = db.prepareStatement("UPDATE claim SET due_by = ? WHERE id = ?")) {
            while (rs.next()) {
                Set<LocalDate> on = holidays.getOrDefault(rs.getString(2), Set.of());
                LocalDate date = rs.getDate(3).toLocalDate();
                LocalDate fixed = rs.getDate(4).toLocalDate();
                LocalDate unmoved = fixed;
                while (unmoved.isAfter(date) && on.contains(unmoved.minusDays(1))) {
                    unmoved = unmoved.minusDays(1);
                }
                long terms = Math.max(0, ChronoUnit.DAYS.between(date, unmoved));
                LocalDate dueBy = BusinessDays.after(date, (int) terms, on);
                if (!dueBy.equals(fixed)) {
                    update.setDate(1, Date.valueOf(dueBy));
                    update.setLong(2, rs.getLong(1));
                    update.executeUpdate();
                }
            }
        }
    }
}
