package net.officefloor.hq.app.sheet;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward clones a sheet to another id, one never used. The clone takes the sheet's today, its
 * settings, roles, rates, holidays, void reasons, templates, people (with their grades, terms,
 * contacts, aliases, holds, retirements and patrons), pools, crews, periods (all open) and claims (their
 * status, frozen figures, dates, notes, tags and logs). The claims are numbered afresh by the
 * clone's own numbering, in the order the originals were opened. Statements are not copied (so no
 * claim of the clone is stated), nor are watches, delegations or the sheet's history.
 * <p>
 * The clone remembers its source: a grade with no rate in force on a date on the clone nor on its
 * parents takes the source's (see {@code RateRepository#lineage}).
 * <p>
 * The source sheet records {@code SHEET_CLONE_MADE to=<id>}; the clone records
 * {@code SHEET_CLONED from=<id>}, then a ROLLUP line for every person and its TOTALS.
 */
@Service
public class SheetCloneService {

    private final JdbcTemplate jdbc;
    private final SheetService sheets;
    private final SheetRepository sheetRepository;
    private final RoleService roles;
    private final RollupService rollup;
    private final Audit audit;
    private final Map<String, List<String>> columns = new ConcurrentHashMap<>();

    @PersistenceContext
    private EntityManager em;

    public SheetCloneService(JdbcTemplate jdbc, SheetService sheets, SheetRepository sheetRepository,
                             RoleService roles, RollupService rollup, Audit audit) {
        this.jdbc = jdbc;
        this.sheets = sheets;
        this.sheetRepository = sheetRepository;
        this.roles = roles;
        this.rollup = rollup;
        this.audit = audit;
    }

    /**
     * Clones {@code sheetId} to {@code to}. Refused (403) to anyone but a steward, and (409) when
     * {@code to} has been used already (this sheet's own id among them).
     */
    @Transactional
    public Sheet cloneTo(String sheetId, String user, String to) {
        sheets.lock(sheetId);
        String by = user.strip();
        String target = to.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new PermissionDeniedException(by + " is not a steward: only a steward may clone the sheet");
        }
        if (target.equals(sheetId) || sheetRepository.existsById(target)) {
            throw new SheetCloneException("Sheet " + target + " has been used: a sheet is cloned only to an empty one");
        }
        em.flush();

        // The sheet itself: everything but who made it, when, the archive flag and its numbering.
        copy("SHEET", "\"ID\" = ?", new Object[] {sheetId}, false, Map.of(
                "ID", r -> target,
                "CREATED_BY", r -> by,
                "CREATED_AT", r -> Timestamp.from(Instant.now()),
                "ARCHIVED", r -> false,
                "CLONED_FROM", r -> sheetId,
                "LAST_CLAIM_NUMBER", r -> 0L));

        Function<Map<String, Object>, Object> sheetCol = r -> target;
        for (String table : List.of("SETTING_VALUE", "POLICY_VERSION", "SHEET_PERMISSION", "SHEET_ROLE", "RATE", "HOLIDAY",
                "VOID_REASON", "CLAIM_TEMPLATE", "SHEET_TAG")) {
            copy(table, "\"SHEET_ID\" = ?", new Object[] {sheetId}, hasId(table), Map.of("SHEET_ID", sheetCol));
        }

        // People, in list order, and everything kept with them.
        Map<Long, Long> people = copy("PERSON", "\"SHEET_ID\" = ?", new Object[] {sheetId}, true, Map.of(
                "SHEET_ID", sheetCol, "VERSION", r -> 0L));
        String ofPeople = "\"PERSON_ID\" IN (SELECT \"ID\" FROM \"PERSON\" WHERE \"SHEET_ID\" = ?)";
        Function<Map<String, Object>, Object> personCol = r -> people.get(asLong(r.get("PERSON_ID")));
        for (String table : List.of("PERSON_GRADE", "PERSON_TERMS", "PERSON_HOLD", "PERSON_RETIREMENT", "PERSON_ALIAS")) {
            copy(table, ofPeople, new Object[] {sheetId}, false, Map.of("PERSON_ID", personCol));
        }
        copy("PATRON", "\"SHEET_ID\" = ?", new Object[] {sheetId}, true, Map.of(
                "SHEET_ID", sheetCol, "PERSON_ID", personCol,
                "PATRON_ID", r -> people.get(asLong(r.get("PATRON_ID")))));

        // Pools and their members (a person or another pool).
        Map<Long, Long> pools = copy("POOL", "\"SHEET_ID\" = ?", new Object[] {sheetId}, true,
                Map.of("SHEET_ID", sheetCol));
        copy("POOL_MEMBER", "\"POOL_ID\" IN (SELECT \"ID\" FROM \"POOL\" WHERE \"SHEET_ID\" = ?)",
                new Object[] {sheetId}, true, Map.of(
                        "POOL_ID", r -> pools.get(asLong(r.get("POOL_ID"))),
                        "PERSON_ID", r -> r.get("PERSON_ID") == null ? null : people.get(asLong(r.get("PERSON_ID"))),
                        "MEMBER_POOL_ID", r -> r.get("MEMBER_POOL_ID") == null ? null
                                : pools.get(asLong(r.get("MEMBER_POOL_ID")))));

        // Crews, their leads and members.
        Map<Long, Long> crews = copy("CREW", "\"SHEET_ID\" = ?", new Object[] {sheetId}, true, Map.of(
                "SHEET_ID", sheetCol, "LEAD_PERSON_ID", r -> people.get(asLong(r.get("LEAD_PERSON_ID")))));
        copy("CREW_MEMBER", "\"CREW_ID\" IN (SELECT \"ID\" FROM \"CREW\" WHERE \"SHEET_ID\" = ?)",
                new Object[] {sheetId}, true, Map.of(
                        "CREW_ID", r -> crews.get(asLong(r.get("CREW_ID"))), "PERSON_ID", personCol));

        // Periods, every one open.
        copy("PERIOD", "\"SHEET_ID\" = ?", new Object[] {sheetId}, true, Map.of(
                "SHEET_ID", sheetCol, "CLOSED", r -> false, "SOFT_CLOSED", r -> false, "CLOSED_TOTAL", r -> null,
                "LOCKED", r -> false));

        Map<Long, Long> claims = copyClaims(sheetId, target, people);

        copy("CLAIM_LOG", "\"SHEET_ID\" = ?", new Object[] {sheetId}, true, Map.of(
                "SHEET_ID", sheetCol, "CLAIM_ID", r -> claims.get(asLong(r.get("CLAIM_ID")))));
        copy("CLAIM_COMMENT", "\"SHEET_ID\" = ?", new Object[] {sheetId}, true, Map.of(
                "SHEET_ID", sheetCol, "CLAIM_ID", r -> claims.get(asLong(r.get("CLAIM_ID")))));

        renumber(sheetId, target, claims);

        audit.recordOnCommit("SHEET_CLONE_MADE sheet=" + sheetId + " by=" + by + " to=" + target);
        audit.recordOnCommit("SHEET_CLONED sheet=" + target + " by=" + by + " from=" + sheetId);
        rollup.recordChanges(target, by, new RollupService.Snapshot(Map.of(), "", "", ""));
        return sheets.get(target);
    }

    /**
     * The claims, added to the clone person by person (in list order), each person's oldest first, so
     * each keeps its place in its person's list. None stated (statements are not copied), none
     * locked, numbers given afresh later.
     */
    private Map<Long, Long> copyClaims(String sheetId, String target, Map<Long, Long> people) {
        Map<Long, Long> position = new HashMap<>();
        jdbc.query("SELECT \"ID\", \"POSITION\" FROM \"PERSON\" WHERE \"SHEET_ID\" = ?",
                rs -> { position.put(rs.getLong(1), rs.getLong(2)); }, sheetId);
        List<Map<String, Object>> rows = rows("CLAIM", "\"SHEET_ID\" = ?", new Object[] {sheetId});
        rows.sort(Comparator.<Map<String, Object>>comparingLong(r -> position.getOrDefault(asLong(r.get("PERSON_ID")), Long.MAX_VALUE))
                .thenComparingLong(r -> asLong(r.get("PERSON_ID")))
                .thenComparingLong(r -> asLong(r.get("LISTED")))
                .thenComparingLong(r -> asLong(r.get("ID"))));
        Map<Long, Long> ids = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Map<String, Function<Map<String, Object>, Object>> set = new HashMap<>();
            set.put("SHEET_ID", r -> target);
            set.put("PERSON_ID", r -> people.get(asLong(r.get("PERSON_ID"))));
            set.put("CLAIM_NUMBER", r -> null);
            set.put("FORMER_NUMBERS", r -> null);
            set.put("STATED", r -> false);
            set.put("STATED_DUE", r -> null);
            set.put("LOCKED_BY", r -> null);
            set.put("LISTED", r -> jdbc.queryForObject("SELECT NEXT VALUE FOR claim_listed_seq", Long.class));
            ids.put(asLong(row.get("ID")), insert("CLAIM", row, true, set));
        }
        return ids;
    }

    /**
     * Numbers the clone's claims afresh: each original that carries a number gives its copy the
     * clone's next one, in the order the originals were opened (by the sheet's today when each was
     * opened, then by the order they were added to the clone). A correction's and a split's reference
     * to a claim number follow it to the new number.
     */
    private void renumber(String sheetId, String target, Map<Long, Long> claims) {
        record Numbered(long oldId, long newId, String number, LocalDate opened, LocalDate dueBy) {}
        Map<Long, LocalDate> opened = new HashMap<>();
        jdbc.query("SELECT \"CLAIM_ID\", MIN(\"ON_DATE\") FROM \"CLAIM_LOG\" WHERE \"SHEET_ID\" = ? AND \"STATUS\" = 'OPEN'"
                + " GROUP BY \"CLAIM_ID\"", rs -> { opened.put(rs.getLong(1), rs.getDate(2).toLocalDate()); }, sheetId);
        List<Numbered> numbered = new ArrayList<>();
        jdbc.query("SELECT \"ID\", \"CLAIM_NUMBER\", \"DUE_BY\", \"CLAIM_DATE\" FROM \"CLAIM\" WHERE \"SHEET_ID\" = ?"
                + " AND \"CLAIM_NUMBER\" IS NOT NULL", rs -> {
            long id = rs.getLong(1);
            LocalDate on = opened.getOrDefault(id, rs.getDate(4).toLocalDate());
            numbered.add(new Numbered(id, claims.get(id), rs.getString(2), on, rs.getDate(3).toLocalDate()));
        }, sheetId);
        numbered.sort(Comparator.comparing(Numbered::opened).thenComparingLong(Numbered::newId));

        Sheet clone = sheets.get(target);
        boolean byPeriod = clone.periodNumberingOn();
        List<Map<String, Object>> periods = jdbc.queryForList(
                "SELECT \"NAME\", \"FROM_DATE\", \"TO_DATE\" FROM \"PERIOD\" WHERE \"SHEET_ID\" = ? ORDER BY \"FROM_DATE\"", target);
        Map<String, Long> lastIn = new HashMap<>();
        Map<Integer, Long> fiscalLast = new HashMap<>();
        Map<String, String> renumbered = new HashMap<>();
        for (Numbered n : numbered) {
            String number;
            if (byPeriod) {
                String prefix = periods.stream()
                        .filter(p -> !n.dueBy().isBefore(asDate(p.get("FROM_DATE"))) && !n.dueBy().isAfter(asDate(p.get("TO_DATE"))))
                        .map(p -> (String) p.get("NAME"))
                        .findFirst().orElse("X") + "-";
                long next = lastIn.merge(prefix, 1L, Long::sum);
                number = prefix + next;
            } else {
                int year = clone.fiscalYearOf(n.dueBy());
                number = "FY" + year + "-" + fiscalLast.merge(year, 1L, Long::sum);
            }
            renumbered.put(n.number(), number);
            jdbc.update("UPDATE \"CLAIM\" SET \"CLAIM_NUMBER\" = ? WHERE \"ID\" = ?", number, n.newId());
        }
        for (Map.Entry<Integer, Long> fy : fiscalLast.entrySet()) {
            jdbc.update("INSERT INTO \"CLAIM_NUMBER_COUNTER\" (\"SHEET_ID\", \"FISCAL_YEAR\", \"LAST_NUMBER\") VALUES (?, ?, ?)",
                    target, fy.getKey(), fy.getValue());
        }
        for (String col : List.of("CORRECTS", "SPLIT_FROM")) {
            List<Map<String, Object>> refs = jdbc.queryForList("SELECT \"ID\", \"" + col + "\" AS REF FROM \"CLAIM\""
                    + " WHERE \"SHEET_ID\" = ? AND \"" + col + "\" IS NOT NULL", target);
            for (Map<String, Object> ref : refs) {
                String now = renumbered.get((String) ref.get("REF"));
                if (now != null) {
                    jdbc.update("UPDATE \"CLAIM\" SET \"" + col + "\" = ? WHERE \"ID\" = ?", now, ref.get("ID"));
                }
            }
        }
    }

    /** Copies the rows of {@code table} matching {@code where}, in id order; the old id to the new for a table with ids. */
    private Map<Long, Long> copy(String table, String where, Object[] args, boolean hasId,
                                 Map<String, Function<Map<String, Object>, Object>> set) {
        Map<Long, Long> ids = new LinkedHashMap<>();
        for (Map<String, Object> row : rows(table, where, args)) {
            Long made = insert(table, row, hasId, set);
            if (hasId) {
                ids.put(asLong(row.get("ID")), made);
            }
        }
        return ids;
    }

    private List<Map<String, Object>> rows(String table, String where, Object[] args) {
        List<String> cols = columns(table);
        String order = cols.contains("ID") ? " ORDER BY \"ID\"" : "";
        return new ArrayList<>(jdbc.queryForList("SELECT " + String.join(", ", cols.stream().map(c -> "\"" + c + "\"").toList())
                + " FROM \"" + table + "\" WHERE " + where + order, args));
    }

    /** Inserts a copy of {@code row} with the {@code set} columns replaced; the new id for a table with ids. */
    private Long insert(String table, Map<String, Object> row, boolean hasId,
                        Map<String, Function<Map<String, Object>, Object>> set) {
        List<String> cols = new ArrayList<>(columns(table));
        if (hasId) {
            cols.remove("ID");
        }
        List<Object> values = new ArrayList<>();
        for (String c : cols) {
            Function<Map<String, Object>, Object> f = set.get(c);
            values.add(f != null ? f.apply(row) : row.get(c));
        }
        String sql = "INSERT INTO \"" + table + "\" (" + String.join(", ", cols.stream().map(c -> "\"" + c + "\"").toList())
                + ") VALUES (" + String.join(", ", cols.stream().map(c -> "?").toList()) + ")";
        if (!hasId) {
            jdbc.update(sql, values.toArray());
            return null;
        }
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, new String[] {"ID"});
            for (int i = 0; i < values.size(); i++) {
                ps.setObject(i + 1, values.get(i));
            }
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }

    private boolean hasId(String table) {
        return columns(table).contains("ID");
    }

    /** The table's stored (not generated) columns. */
    private List<String> columns(String table) {
        return columns.computeIfAbsent(table, t -> jdbc.execute((ConnectionCallback<List<String>>) con -> columnsOf(con, t)));
    }

    private static List<String> columnsOf(Connection con, String table) throws SQLException {
        DatabaseMetaData md = con.getMetaData();
        List<String> out = new ArrayList<>();
        try (ResultSet rs = md.getColumns(null, "PUBLIC", table.toUpperCase(Locale.ROOT), "%")) {
            while (rs.next()) {
                if (!"YES".equalsIgnoreCase(rs.getString("IS_GENERATEDCOLUMN"))) {
                    out.add(rs.getString("COLUMN_NAME"));
                }
            }
        }
        return out;
    }

    private static long asLong(Object value) {
        return ((Number) value).longValue();
    }

    private static LocalDate asDate(Object value) {
        if (value instanceof LocalDate d) return d;
        if (value instanceof Date d) return d.toLocalDate();
        return LocalDate.parse(value.toString());
    }
}
