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
 * Terms now count business days. Every claim's due-by is worked out again as the terms-th business
 * day after its date (skipping Saturdays, Sundays and the sheet's holidays as they stand now), with
 * the terms it was fixed with. Those terms are recovered from its stored due-by: the calendar days
 * from its date to its due-by, less the run of holidays the due-by was moved past.
 */
public class V54__business_day_due_by extends BaseJavaMigration {

    private record Row(long id, String sheet, LocalDate date, LocalDate dueBy) {
    }

    @Override
    public void migrate(Context context) throws Exception {
        Connection db = context.getConnection();
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        try (Statement st = db.createStatement();
                ResultSet rs = st.executeQuery("SELECT sheet_id, holiday_date FROM holiday")) {
            while (rs.next()) {
                holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getDate(2).toLocalDate());
            }
        }
        List<Row> rows = new ArrayList<>();
        try (Statement st = db.createStatement();
                ResultSet rs = st.executeQuery("SELECT id, sheet_id, claim_date, due_by FROM claim")) {
            while (rs.next()) {
                rows.add(new Row(rs.getLong(1), rs.getString(2), rs.getDate(3).toLocalDate(),
                        rs.getDate(4).toLocalDate()));
            }
        }
        try (PreparedStatement up = db.prepareStatement("UPDATE claim SET due_by = ? WHERE id = ?")) {
            for (Row r : rows) {
                Set<LocalDate> off = holidays.getOrDefault(r.sheet(), Set.of());
                long terms = ChronoUnit.DAYS.between(r.date(), r.dueBy());
                while (terms > 1 && off.contains(r.date().plusDays(terms - 1))) {
                    terms--;
                }
                LocalDate dueBy = HolidayService.businessDaysAfter(r.date(), (int) Math.max(0, terms), off);
                up.setDate(1, Date.valueOf(dueBy));
                up.setLong(2, r.id());
                up.addBatch();
            }
            up.executeBatch();
        }
    }
}
