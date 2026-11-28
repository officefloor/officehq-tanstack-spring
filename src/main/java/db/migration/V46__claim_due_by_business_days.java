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
import net.officefloor.hq.app.holidays.HolidayService;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Terms now count business days. Every claim already on a sheet has its due-by worked out again: the terms it was fixed
 * with (the calendar days from its date to the due-by it holds) counted as business days after its date, skipping
 * Saturdays, Sundays and the holidays on its sheet now. A holiday added later leaves the due-by as it is.
 */
public class V46__claim_due_by_business_days extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        var conn = context.getConnection();
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("select sheet_id, holiday_date from holiday")) {
            while (rs.next()) {
                holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getDate(2).toLocalDate());
            }
        }
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("select id, sheet_id, claim_date, due_by from claim");
             PreparedStatement up = conn.prepareStatement("update claim set due_by = ? where id = ?")) {
            while (rs.next()) {
                LocalDate date = rs.getDate(3).toLocalDate();
                LocalDate old = rs.getDate(4).toLocalDate();
                int terms = (int) Math.max(0, ChronoUnit.DAYS.between(date, old));
                LocalDate dueBy = HolidayService.businessDaysAfter(date, terms,
                        holidays.getOrDefault(rs.getString(2), Set.of()));
                if (!dueBy.equals(old)) {
                    up.setDate(1, Date.valueOf(dueBy));
                    up.setLong(2, rs.getLong(1));
                    up.executeUpdate();
                }
            }
        }
    }
}
