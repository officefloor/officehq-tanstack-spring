package db.migration;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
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
 * Each claim keeps the terms (in business days) its due-by was fixed with, so a holiday added later
 * can work its due-by out again. A claim already on a sheet is given the business days from its
 * date to its due-by, skipping weekends and the holidays on its sheet now.
 */
public class V58__claim_terms extends BaseJavaMigration {

    private record Row(long id, String sheetId, LocalDate date, LocalDate dueBy) {
    }

    @Override
    public void migrate(Context context) throws Exception {
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        List<Row> rows = new ArrayList<>();
        try (Statement st = context.getConnection().createStatement()) {
            st.execute("ALTER TABLE claim ADD COLUMN terms INTEGER");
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
                .prepareStatement("UPDATE claim SET terms = ? WHERE id = ?")) {
            for (Row row : rows) {
                Set<LocalDate> off = holidays.getOrDefault(row.sheetId(), Set.of());
                int terms = 0;
                for (LocalDate d = row.date().plusDays(1); !d.isAfter(row.dueBy()); d = d.plusDays(1)) {
                    if (HolidayService.isBusinessDay(off, d)) {
                        terms++;
                    }
                }
                ps.setInt(1, terms);
                ps.setLong(2, row.id());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }
}
