package db.migration;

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
import net.officefloor.hq.app.holidays.HolidayService;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Terms now count business days. Every claim already on a sheet has its due-by worked out again:
 * the terms it was fixed with (the days from its date to the due-by it was given) counted as
 * business days after its date, skipping Saturdays, Sundays and the holidays on its sheet now.
 */
public class V52__business_day_terms extends BaseJavaMigration {

    private record Row(long id, String sheetId, LocalDate date, LocalDate dueBy) {
    }

    @Override
    public void migrate(Context context) throws Exception {
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        List<Row> rows = new ArrayList<>();
        try (Statement st = context.getConnection().createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT sheet_id, holiday_date FROM holiday")) {
                while (rs.next()) {
                    holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>())
                            .add(rs.getDate(2).toLocalDate());
                }
            }
            try (ResultSet rs = st.executeQuery("SELECT id, sheet_id, claim_date, due_by FROM claim")) {
                while (rs.next()) {
                    rows.add(new Row(rs.getLong(1), rs.getString(2), rs.getDate(3).toLocalDate(),
                            rs.getDate(4).toLocalDate()));
                }
            }
        }
        try (PreparedStatement ps = context.getConnection()
                .prepareStatement("UPDATE claim SET due_by = ? WHERE id = ?")) {
            for (Row row : rows) {
                int terms = (int) Math.max(0, ChronoUnit.DAYS.between(row.date(), row.dueBy()));
                LocalDate dueBy = HolidayService.businessDaysAfter(
                        holidays.getOrDefault(row.sheetId(), Set.of()), row.date(), terms);
                ps.setDate(1, Date.valueOf(dueBy));
                ps.setLong(2, row.id());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }
}
