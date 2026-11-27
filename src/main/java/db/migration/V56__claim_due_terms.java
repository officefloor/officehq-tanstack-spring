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
 * A claim keeps the terms (business days) its due-by was fixed with, so the due-by can be worked out
 * again when a holiday is added. Every claim already held with a due-by takes the business days from
 * its date to its due-by, over the holidays on its sheet now.
 */
public class V56__claim_due_terms extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection db = context.getConnection();
        try (Statement s = db.createStatement()) {
            s.execute("ALTER TABLE claim ADD COLUMN due_terms INT");
        }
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
                PreparedStatement update = db.prepareStatement("UPDATE claim SET due_terms = ? WHERE id = ?")) {
            while (rs.next()) {
                Set<LocalDate> on = holidays.getOrDefault(rs.getString(2), Set.of());
                LocalDate date = rs.getDate(3).toLocalDate();
                LocalDate dueBy = rs.getDate(4).toLocalDate();
                int terms = 0;
                for (LocalDate d = date.plusDays(1); !d.isAfter(dueBy); d = d.plusDays(1)) {
                    if (BusinessDays.isBusinessDay(d, on)) {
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
