package db.migration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.holidays.HolidayService;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * A claim keeps the terms its due-by was fixed with (the business days after its date), so a holiday added later can
 * work its due-by out again. Every claim already on a sheet takes the business days from its date to the due-by it
 * holds, skipping Saturdays, Sundays and the holidays on its sheet now.
 */
public class V52__claim_terms extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        var conn = context.getConnection();
        try (Statement st = conn.createStatement()) {
            st.execute("ALTER TABLE claim ADD COLUMN terms INT NOT NULL DEFAULT 0");
        }
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("select sheet_id, holiday_date from holiday")) {
            while (rs.next()) {
                holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getDate(2).toLocalDate());
            }
        }
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("select id, sheet_id, claim_date, due_by from claim");
             PreparedStatement up = conn.prepareStatement("update claim set terms = ? where id = ?")) {
            while (rs.next()) {
                LocalDate date = rs.getDate(3).toLocalDate();
                LocalDate dueBy = rs.getDate(4).toLocalDate();
                Set<LocalDate> days = holidays.getOrDefault(rs.getString(2), Set.of());
                int terms = 0;
                for (LocalDate d = date.plusDays(1); !d.isAfter(dueBy); d = d.plusDays(1)) {
                    if (HolidayService.isBusinessDay(d, days)) terms++;
                }
                if (terms > 0) {
                    up.setInt(1, terms);
                    up.setLong(2, rs.getLong(1));
                    up.executeUpdate();
                }
            }
        }
    }
}
