package net.officefloor.hq.app.sheet;

import java.sql.PreparedStatement;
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
import java.util.function.Consumer;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Cloning a sheet to another id (a steward only; the other id must never have been used). The clone
 * gets the sheet's today, settings, roles, rates, holidays, void reasons, templates, people (with their
 * grades, terms, contacts, aliases, tags, holds, retirements and patrons), pools, periods (all open) and
 * claims (status, frozen figures, dates, notes, tags and logs). Claims that had a number take fresh ones
 * by the clone's own numbering, in the order they were opened (by the sheet's today when each was
 * opened, then in the order they are added to the clone: by person, then as added). Statements (and
 * the figures they bound) are not copied, nor are watches, comments, references or settle batches.
 *
 * <p>The copy is made row by row through the store's own tables, so every column a table holds is
 * carried unless named here.
 */
@Service
public class SheetCloneService {

    private final JdbcTemplate jdbc;
    private final SheetService sheets;
    private final RoleService roles;
    private final RollupService rollup;
    private final Audit audit;
    /** The stored (not generated) columns of each table. */
    private final Map<String, List<String>> columns = new ConcurrentHashMap<>();

    public SheetCloneService(JdbcTemplate jdbc, SheetService sheets, RoleService roles, RollupService rollup,
            Audit audit) {
        this.jdbc = jdbc;
        this.sheets = sheets;
        this.roles = roles;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** Clones the sheet to {@code toSheetId}. Refuses (409) anyone but a steward, a malformed id, and
     *  an id already used (this sheet's own included); a refusal writes nothing. */
    @Transactional
    public String cloneSheet(String sheetId, String user, String toSheetId) {
        String to = toSheetId == null ? "" : toSheetId.strip();
        if (!roles.isSteward(sheetId, user)) {
            throw conflict("only a steward may clone the sheet");
        }
        if (to.isEmpty() || !to.matches("[A-Za-z0-9_.-]{1,100}")) {
            throw conflict("no such sheet");
        }
        if (to.equals(sheetId) || sheets.exists(to)) {
            throw conflict("the other sheet is already in use");
        }
        Sheet source = sheets.lock(sheetId, user);
        try {
            copy(source, to, user);
        } catch (DataIntegrityViolationException raced) {
            // Another user started the other sheet at the same moment.
            throw conflict("the other sheet is already in use");
        }
        audit.recordChange("SHEET_CLONE_MADE sheet=" + sheetId + " by=" + user + " to=" + to);
        audit.recordChange("SHEET_CLONED sheet=" + to + " by=" + user + " from=" + sheetId);
        rollup.recordAll(to, user);
        return to;
    }

    private void copy(Sheet source, String to, String user) {
        String from = source.getId();

        // The sheet itself: its today and undated settings; a fresh numbering, no batches, not archived.
        for (Map<String, Object> row : rows("sheet", "id = ?", from)) {
            row.put("ID", to);
            row.put("CREATED_BY", user);
            row.put("CREATED_AT", Timestamp.from(Instant.now()));
            row.put("ARCHIVED", false);
            row.put("LAST_CLAIM_NUMBER", 0L);
            row.put("LAST_SETTLE_BATCH", 0L);
            insert("sheet", row, false);
        }
        for (Map<String, Object> row : rows("sheet_parent", "sheet_ref = ?", from)) {
            row.put("SHEET_REF", to);
            insert("sheet_parent", row, false);
        }
        // The sheet it was cloned from: a grade with no rate in force here nor on its parents takes its.
        jdbc.update("INSERT INTO sheet_source (sheet_ref, source_ref) VALUES (?, ?)", to, from);
        // Its added grades, in the order added.
        jdbc.update("INSERT INTO grade_added (sheet_ref, grade) SELECT ?, grade FROM grade_added WHERE sheet_ref = ? ORDER BY id",
                to, from);

        // What the sheet keeps on its own: settings, roles, rates, holidays, void reasons, templates, tags.
        for (String table : List.of("sheet_setting", "sheet_setting_log")) {
            copyAll(table, "sheet_id = ?", from, false, row -> row.put("SHEET_ID", to));
        }
        for (String table : List.of("sheet_role", "delegation", "rate", "rate_version", "rate_log", "holiday", "grade_retired", "void_reason",
                "claim_template", "sheet_tag")) {
            copyAll(table, "sheet_id = ? ORDER BY id", from, true, row -> row.put("SHEET_ID", to));
        }

        // The people, in list order, with what each of them keeps.
        Map<Long, Long> people = new LinkedHashMap<>();
        Map<Long, Integer> position = new HashMap<>();
        for (Map<String, Object> row : rows("person", "sheet_id = ? ORDER BY position, id", from)) {
            Long old = id(row);
            position.put(old, ((Number) row.get("POSITION")).intValue());
            row.put("SHEET_ID", to);
            row.put("VERSION", 0L);
            people.put(old, insert("person", row, true));
        }
        for (String table : List.of("person_grade", "person_terms", "person_hold", "person_retirement")) {
            for (Map.Entry<Long, Long> p : people.entrySet()) {
                copyAll(table, "person_id = ? ORDER BY id", p.getKey(), true, row -> row.put("PERSON_ID", p.getValue()));
            }
        }
        copyAll("person_alias", "sheet_id = ? ORDER BY id", from, true, row -> {
            row.put("SHEET_ID", to);
            row.put("PERSON_ID", people.get(asLong(row.get("PERSON_ID"))));
        });
        copyAll("person_patron", "sheet_id = ? ORDER BY id", from, true, row -> {
            row.put("SHEET_ID", to);
            row.put("PERSON_ID", people.get(asLong(row.get("PERSON_ID"))));
            row.put("PATRON_ID", people.get(asLong(row.get("PATRON_ID"))));
        });

        // Pools (a pool may be a member of another), then their members.
        Map<Long, Long> pools = new HashMap<>();
        for (Map<String, Object> row : rows("pool", "sheet_id = ? ORDER BY id", from)) {
            Long old = id(row);
            row.put("SHEET_ID", to);
            pools.put(old, insert("pool", row, true));
        }
        copyAll("pool_member", "sheet_id = ? ORDER BY id", from, true, row -> {
            row.put("SHEET_ID", to);
            row.put("POOL_ID", pools.get(asLong(row.get("POOL_ID"))));
            if (row.get("PERSON_ID") != null) {
                row.put("PERSON_ID", people.get(asLong(row.get("PERSON_ID"))));
            }
            if (row.get("MEMBER_POOL_ID") != null) {
                row.put("MEMBER_POOL_ID", pools.get(asLong(row.get("MEMBER_POOL_ID"))));
            }
        });

        // Crews (each with its lead), then their members.
        Map<Long, Long> crews = new HashMap<>();
        for (Map<String, Object> row : rows("crew", "sheet_id = ? ORDER BY id", from)) {
            Long old = id(row);
            row.put("SHEET_ID", to);
            row.put("LEAD_PERSON_ID", people.get(asLong(row.get("LEAD_PERSON_ID"))));
            crews.put(old, insert("crew", row, true));
        }
        copyAll("crew_member", "sheet_id = ? ORDER BY id", from, true, row -> {
            row.put("SHEET_ID", to);
            row.put("CREW_ID", crews.get(asLong(row.get("CREW_ID"))));
            row.put("PERSON_ID", people.get(asLong(row.get("PERSON_ID"))));
        });

        // Periods, all open: nothing fixed by a close or soft-close is carried.
        copyAll("period", "sheet_id = ? ORDER BY id", from, true, row -> {
            row.put("SHEET_ID", to);
            row.put("CLOSED", false);
            row.put("SOFT_CLOSED", false);
            row.put("CLOSED_TOTAL", null);
        });

        // The claims, as added, then their logs.
        record Copied(long id, Long oldId, Long oldPerson, String oldNumber, LocalDate dueBy) {}
        List<Copied> copied = new ArrayList<>();
        Map<Long, Long> claims = new HashMap<>();
        for (Map<String, Object> row : rows("claim", "sheet_id = ? ORDER BY id", from)) {
            Long old = id(row);
            Long oldPerson = asLong(row.get("PERSON_ID"));
            String oldNumber = (String) row.get("CLAIM_NUMBER");
            LocalDate dueBy = asDate(row.get("DUE_BY"));
            row.put("SHEET_ID", to);
            row.put("PERSON_ID", people.get(oldPerson));
            row.put("CLAIM_NUMBER", null);
            row.put("FORMER_NUMBERS", "");
            row.put("STATED", false);
            row.put("STATED_DUE", null);
            row.put("LOCKED_BY", null);
            row.put("SETTLE_BATCH", null);
            row.put("EXTERNAL_REF", null);
            long fresh = insert("claim", row, true);
            claims.put(old, fresh);
            copied.add(new Copied(fresh, old, oldPerson, oldNumber, dueBy));
        }
        Map<Long, LocalDate> openedOn = new HashMap<>();
        Map<Long, LocalDate> firstChange = new HashMap<>();
        for (Map<String, Object> row : rows("claim_log", "sheet_id = ? ORDER BY id", from)) {
            Long oldClaim = asLong(row.get("CLAIM_ID"));
            String status = String.valueOf(row.get("STATUS"));
            LocalDate on = asDate(row.get("CHANGED_ON"));
            if (status.equals("OPEN")) {
                openedOn.putIfAbsent(oldClaim, on);
            } else if (!status.equals("DRAFT")) {
                firstChange.putIfAbsent(oldClaim, on);
            }
            Long fresh = claims.get(oldClaim);
            if (fresh == null) {
                continue;
            }
            row.put("SHEET_ID", to);
            row.put("CLAIM_ID", fresh);
            insert("claim_log", row, true);
        }

        // Fresh numbers, in the order the claims were opened, by the clone's own numbering.
        LocalDate today = source.getToday();
        LocalDate numberingFrom = source.getPeriodNumberingFrom();
        boolean byPeriod = numberingFrom != null && !today.isBefore(numberingFrom);
        List<Map<String, Object>> periods = byPeriod ? rows("period", "sheet_id = ? ORDER BY from_date", to) : List.of();
        List<Copied> numbered = new ArrayList<>(copied.stream().filter(c -> c.oldNumber() != null).toList());
        Comparator<Copied> opened = Comparator.comparing((Copied c) -> openedOn.getOrDefault(c.oldId(),
                firstChange.getOrDefault(c.oldId(), LocalDate.MIN)));
        numbered.sort(opened.thenComparing(c -> position.getOrDefault(c.oldPerson(), 0))
                .thenComparing(Copied::oldPerson).thenComparing(Copied::oldId));
        Map<String, String> renumbered = new HashMap<>();
        Map<String, Long> lastByPrefix = new HashMap<>();
        long last = 0;
        Map<String, Long> lastByYear = new java.util.TreeMap<>();
        for (Copied c : numbered) {
            String fresh;
            if (byPeriod) {
                String prefix = periods.stream()
                        .filter(p -> !asDate(p.get("FROM_DATE")).isAfter(c.dueBy()) && !asDate(p.get("TO_DATE")).isBefore(c.dueBy()))
                        .map(p -> (String) p.get("NAME")).findFirst().orElse("X") + "-";
                fresh = prefix + lastByPrefix.merge(prefix, 1L, Long::sum);
            } else {
                String fiscalYear = source.fiscalYearName(c.dueBy());
                long n = lastByYear.merge(fiscalYear, 1L, Long::sum);
                fresh = fiscalYear + "-" + n;
            }
            renumbered.put(c.oldNumber(), fresh);
            jdbc.update("UPDATE claim SET claim_number = ? WHERE id = ?", fresh, c.id());
        }
        jdbc.update("UPDATE sheet SET last_claim_number = ? WHERE id = ?", last, to);
        for (Map.Entry<String, Long> y : lastByYear.entrySet()) {
            jdbc.update("MERGE INTO sheet_fiscal_number (sheet_id, fiscal_year, last_number) KEY (sheet_id, fiscal_year)"
                    + " VALUES (?, ?, ?)", to, y.getKey(), y.getValue());
        }
        // A correction, or a split, names its claim by the new number.
        for (Copied c : copied) {
            jdbc.update("UPDATE claim SET corrects_number = ?, split_from = ? WHERE id = ?",
                    remap(renumbered, (String) jdbc.queryForObject("SELECT corrects_number FROM claim WHERE id = ?", String.class, c.id())),
                    remap(renumbered, (String) jdbc.queryForObject("SELECT split_from FROM claim WHERE id = ?", String.class, c.id())),
                    c.id());
        }
    }

    private static String remap(Map<String, String> renumbered, String number) {
        return number == null ? null : renumbered.getOrDefault(number, number);
    }

    private void copyAll(String table, String where, Object arg, boolean identity, Consumer<Map<String, Object>> change) {
        for (Map<String, Object> row : rows(table, where, arg)) {
            change.accept(row);
            insert(table, row, identity);
        }
    }

    /** The rows of the table matching the condition, each by its stored columns (upper-cased names). */
    private List<Map<String, Object>> rows(String table, String where, Object arg) {
        List<String> cols = columns(table);
        return jdbc.query("SELECT " + String.join(", ", cols) + " FROM " + table + " WHERE " + where, rs -> {
            List<Map<String, Object>> out = new ArrayList<>();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 0; i < cols.size(); i++) {
                    row.put(cols.get(i), rs.getObject(i + 1));
                }
                out.add(row);
            }
            return out;
        }, arg);
    }

    /** Inserts the row; with {@code identity}, its id is given afresh and returned. */
    private long insert(String table, Map<String, Object> row, boolean identity) {
        List<String> cols = new ArrayList<>(row.keySet());
        if (identity) {
            cols.remove("ID");
        }
        String sql = "INSERT INTO " + table + " (" + String.join(", ", cols) + ") VALUES ("
                + String.join(", ", cols.stream().map(c -> "?").toList()) + ")";
        if (!identity) {
            jdbc.update(sql, cols.stream().map(row::get).toArray());
            return 0;
        }
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, new String[] {"ID"});
            for (int i = 0; i < cols.size(); i++) {
                ps.setObject(i + 1, row.get(cols.get(i)));
            }
            return ps;
        }, keys);
        return ((Number) keys.getKeys().get(keys.getKeys().containsKey("ID") ? "ID" : "id")).longValue();
    }

    private List<String> columns(String table) {
        return columns.computeIfAbsent(table.toUpperCase(Locale.ROOT), t -> jdbc.queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_schema = 'PUBLIC' AND table_name = ?"
                        + " AND is_generated = 'NEVER' ORDER BY ordinal_position", String.class, t));
    }

    private static Long id(Map<String, Object> row) {
        return asLong(row.get("ID"));
    }

    private static Long asLong(Object v) {
        return v == null ? null : ((Number) v).longValue();
    }

    private static LocalDate asDate(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof LocalDate d) {
            return d;
        }
        if (v instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        return LocalDate.parse(v.toString());
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
