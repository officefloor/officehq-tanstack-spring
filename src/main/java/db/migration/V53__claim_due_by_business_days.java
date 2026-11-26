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
import java.util.TreeMap;
import net.officefloor.hq.app.holiday.HolidayService;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Terms now count business days: a claim's due-by is the terms-th business day after its date, skipping
 * every Saturday, Sunday and holiday on the sheet. Every claim already stored is re-worked this way, with
 * the terms it was fixed with and the sheet's holidays now.
 *
 * <p>The terms a claim was fixed with are not stored, so they are recovered from its due-by: its date
 * plus the terms, moved past the holidays. Where more than one number of days could have given that
 * due-by (it sits just after holidays), the terms its person would have had on its date are taken when
 * they are one of them; otherwise the full number of days from its date to its due-by.
 */
public class V53__claim_due_by_business_days extends BaseJavaMigration {

    private record ClaimRow(long id, String sheetId, long personId, LocalDate date, LocalDate dueBy) {
    }

    private record PersonRow(String grade, Integer terms, TreeMap<LocalDate, String> grades) {
    }

    @Override
    public void migrate(Context context) throws Exception {
        var conn = context.getConnection();
        Map<String, Set<LocalDate>> holidays = new HashMap<>();
        Map<String, Map<String, TreeMap<LocalDate, Integer>>> settings = new HashMap<>();
        Map<Long, PersonRow> people = new HashMap<>();
        List<ClaimRow> claims = new ArrayList<>();
        try (Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT sheet_id, holiday_date FROM holiday")) {
                while (rs.next()) {
                    holidays.computeIfAbsent(rs.getString(1), k -> new HashSet<>())
                            .add(rs.getDate(2).toLocalDate());
                }
            }
            try (ResultSet rs = st.executeQuery("SELECT sheet_id, setting_key, from_date, setting_value"
                    + " FROM sheet_setting WHERE setting_key LIKE 'terms%'")) {
                while (rs.next()) {
                    java.math.BigDecimal v = rs.getBigDecimal(4);
                    settings.computeIfAbsent(rs.getString(1), k -> new HashMap<>())
                            .computeIfAbsent(rs.getString(2), k -> new TreeMap<>())
                            .put(rs.getDate(3).toLocalDate(), v == null ? null : v.intValue());
                }
            }
            try (ResultSet rs = st.executeQuery("SELECT id, grade, terms FROM person")) {
                while (rs.next()) {
                    int terms = rs.getInt(3);
                    people.put(rs.getLong(1),
                            new PersonRow(rs.getString(2), rs.wasNull() ? null : terms, new TreeMap<>()));
                }
            }
            try (ResultSet rs = st.executeQuery("SELECT person_id, from_date, grade FROM person_grade")) {
                while (rs.next()) {
                    PersonRow p = people.get(rs.getLong(1));
                    if (p != null) {
                        p.grades().put(rs.getDate(2).toLocalDate(), rs.getString(3));
                    }
                }
            }
            try (ResultSet rs = st.executeQuery("SELECT id, sheet_id, person_id, claim_date, due_by FROM claim")) {
                while (rs.next()) {
                    claims.add(new ClaimRow(rs.getLong(1), rs.getString(2), rs.getLong(3),
                            rs.getDate(4).toLocalDate(), rs.getDate(5).toLocalDate()));
                }
            }
        }
        try (PreparedStatement up = conn.prepareStatement("UPDATE claim SET due_by = ? WHERE id = ?")) {
            for (ClaimRow c : claims) {
                Set<LocalDate> days = holidays.getOrDefault(c.sheetId(), Set.of());
                int terms = recoverTerms(c, days, people.get(c.personId()), settings.get(c.sheetId()));
                LocalDate dueBy = HolidayService.businessDaysAfter(days, c.date(), terms);
                if (!dueBy.equals(c.dueBy())) {
                    up.setDate(1, Date.valueOf(dueBy));
                    up.setLong(2, c.id());
                    up.addBatch();
                }
            }
            up.executeBatch();
        }
    }

    private static int recoverTerms(ClaimRow c, Set<LocalDate> holidays, PersonRow person,
            Map<String, TreeMap<LocalDate, Integer>> settings) {
        int full = (int) Math.max(0, ChronoUnit.DAYS.between(c.date(), c.dueBy()));
        Integer expected = expectedTerms(c.date(), person, settings);
        if (expected != null && expected >= 0 && expected <= full) {
            // The expected terms gave this due-by when every day from date+terms up to it is a holiday.
            boolean fits = true;
            for (LocalDate d = c.date().plusDays(expected); d.isBefore(c.dueBy()); d = d.plusDays(1)) {
                if (!holidays.contains(d)) {
                    fits = false;
                    break;
                }
            }
            if (fits) {
                return expected;
            }
        }
        return full;
    }

    /** The terms the person would have had on the date: their own, else their grade's, else the sheet's. */
    private static Integer expectedTerms(LocalDate date, PersonRow person,
            Map<String, TreeMap<LocalDate, Integer>> settings) {
        if (person == null) {
            return null;
        }
        if (person.terms() != null) {
            return person.terms();
        }
        String grade = person.grade();
        Map.Entry<LocalDate, String> g = person.grades().floorEntry(date);
        if (g != null) {
            grade = g.getValue();
        }
        Map<String, TreeMap<LocalDate, Integer>> s = settings == null ? Map.of() : settings;
        Integer own = inForce(s.get("terms-" + grade), date, null);
        return own != null ? own : inForce(s.get("terms"), date, 14);
    }

    private static Integer inForce(TreeMap<LocalDate, Integer> values, LocalDate date, Integer start) {
        if (values == null) {
            return start;
        }
        Map.Entry<LocalDate, Integer> e = values.floorEntry(date);
        return e == null ? start : e.getValue();
    }
}
