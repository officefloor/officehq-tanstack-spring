package db.migration;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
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
 * Terms count business days. Every claim's due-by is worked out again as the terms-th business day after its date
 * (skipping Saturdays, Sundays and the sheet's holidays as they stand now), with the terms it was fixed with.
 * Those terms are read back from its old due-by: the calendar days from its date to its due-by, less the run of
 * holidays the due-by was moved past (the holidays immediately before it, after the claim's date).
 */
public class V54__business_day_terms extends BaseJavaMigration {

    private record Row(long id, String sheetId, LocalDate date, LocalDate dueBy) {
    }

    @Override
    public void migrate(Context context) throws Exception {
        Connection c = context.getConnection();
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT sheet_id, holiday_date FROM holiday");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getDate(2).toLocalDate());
            }
        }
        List<Row> rows = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT id, sheet_id, claim_date, due_by FROM claim");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                rows.add(new Row(rs.getLong(1), rs.getString(2), rs.getDate(3).toLocalDate(),
                        rs.getDate(4).toLocalDate()));
            }
        }
        try (PreparedStatement ps = c.prepareStatement("UPDATE claim SET due_by = ? WHERE id = ?")) {
            for (Row r : rows) {
                Set<LocalDate> days = holidays.getOrDefault(r.sheetId(), Set.of());
                LocalDate fixed = r.dueBy();
                while (fixed.isAfter(r.date()) && days.contains(fixed.minusDays(1))) {
                    fixed = fixed.minusDays(1);
                }
                int terms = (int) Math.max(0, ChronoUnit.DAYS.between(r.date(), fixed));
                LocalDate dueBy = HolidayService.businessDaysAfter(r.date(), terms, days);
                if (!dueBy.equals(r.dueBy())) {
                    ps.setDate(1, Date.valueOf(dueBy));
                    ps.setLong(2, r.id());
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        }
    }
}
