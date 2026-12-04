package db.migration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.holiday.BusinessDays;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A claim keeps the business-day terms its due-by was fixed with, so a holiday added later can re-fix
 * the due-by with them. A stored claim's terms are the business days after its date up to its due-by,
 * over the holidays on its sheet now.
 */
public class V57__claim_due_terms extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection c = context.getConnection();
        try (Statement s = c.createStatement()) {
            s.execute("ALTER TABLE claim ADD COLUMN due_terms INT");
        }
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        try (Statement s = c.createStatement();
                ResultSet rs = s.executeQuery("SELECT sheet_id, holiday_date FROM holiday")) {
            while (rs.next()) {
                holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getDate(2).toLocalDate());
            }
        }
        try (Statement s = c.createStatement();
                ResultSet rs = s.executeQuery("SELECT id, sheet_id, claim_date, due_by FROM claim");
                PreparedStatement update = c.prepareStatement("UPDATE claim SET due_terms = ? WHERE id = ?")) {
            while (rs.next()) {
                LocalDate date = rs.getDate(3).toLocalDate();
                LocalDate dueBy = rs.getDate(4).toLocalDate();
                Set<LocalDate> days = holidays.getOrDefault(rs.getString(2), Set.of());
                int terms = 0;
                for (LocalDate d = date.plusDays(1); !d.isAfter(dueBy); d = d.plusDays(1)) {
                    if (BusinessDays.isBusinessDay(d, days)) {
                        terms++;
                    }
                }
                update.setInt(1, terms);
                update.setLong(2, rs.getLong(1));
                update.executeUpdate();
            }
        }
    }
}
