package net.officefloor.hq.app.sheet;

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
import java.util.function.Consumer;
import javax.sql.DataSource;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Clone a sheet to another, never used, id. The clone gets the sheet's today, settings, roles and
 * permissions, rates, holidays, void reasons, claim tags, templates, people (with their grades,
 * aliases, holds, retirements and patrons), pools, periods (all open) and claims (with their logs and lines),
 * the claims numbered afresh by the clone's own numbering in the order the originals were opened.
 * Statements, watches, delegations, period totals, comments, retired numbers, the sheet's parent and
 * its as-of history are not copied. The clone records the sheet it was cloned from, whose rates (and
 * its parents' and source's) it falls back on.
 */
@Service
public class SheetCloneService {

    private final JdbcTemplate jdbc;
    private final SheetRepository sheets;
    private final AccessService access;
    private final RollupService rollup;
    private final ApplicationEventPublisher events;
    private final jakarta.persistence.EntityManager entityManager;

    public SheetCloneService(DataSource dataSource, SheetRepository sheets, AccessService access,
            RollupService rollup, ApplicationEventPublisher events, jakarta.persistence.EntityManager entityManager) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.sheets = sheets;
        this.access = access;
        this.rollup = rollup;
        this.events = events;
        this.entityManager = entityManager;
    }

    /**
     * Clone the sheet to the id given. Refused for anyone but a steward on the sheet, and when the
     * other id was ever used (a sheet is kept for it).
     */
    @Transactional
    public void cloneTo(String sheetId, String toId, String user) {
        String by = user.strip();
        Sheet source = sheets.findById(sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such sheet"));
        access.requireSteward(sheetId, by, "Only a steward can clone the sheet");
        // Hold the sheet still while it is copied.
        entityManager.lock(source, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        entityManager.flush();
        if (toId.equals(sheetId) || sheets.existsById(toId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The other sheet is already in use");
        }

        // The sheet's own row.
        Map<String, Object> own = jdbc.queryForMap("SELECT * FROM sheet WHERE id = ?", sheetId);
        own.put("ID", toId);
        own.put("CREATED_BY", by);
        own.put("CREATED_AT", Timestamp.from(Instant.now()));
        own.put("ARCHIVED", false);
        own.put("LAST_CLAIM_NUMBER", 0L);
        own.put("CLONED_FROM", sheetId);
        try {
            insert("SHEET", own, false);
        } catch (DataIntegrityViolationException raced) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The other sheet is already in use");
        }

        // Sheet-wide lists.
        for (String t : List.of("SHEET_SETTING", "SHEET_PERMISSION", "SHEET_ROLE", "HOLIDAY", "VOID_REASON",
                "SHEET_TAG", "CLAIM_TEMPLATE", "SHEET_GRADE", "POLICY_VERSION")) {
            copy(t, "SELECT * FROM " + t + " WHERE sheet_id = ?" + (hasId(t) ? " ORDER BY id" : ""),
                    r -> r.put("SHEET_ID", toId), sheetId);
        }

        // Rates, and each rate's older versions.
        Map<Object, Object> rates = copy("RATE", "SELECT * FROM rate WHERE sheet_id = ? ORDER BY id",
                r -> r.put("SHEET_ID", toId), sheetId);
        copy("RATE_VERSION", "SELECT v.* FROM rate_version v JOIN rate r ON r.id = v.rate_id WHERE r.sheet_id = ?"
                + " ORDER BY v.id", r -> r.put("RATE_ID", rates.get(r.get("RATE_ID"))), sheetId);

        // People, in their list order, and what hangs off each.
        Map<Object, Object> people = copy("PERSON", "SELECT * FROM person WHERE sheet_id = ? ORDER BY position, id",
                r -> r.put("SHEET_ID", toId), sheetId);
        for (String t : List.of("PERSON_GRADE", "PERSON_ALIAS", "PERSON_HOLD", "PERSON_RETIREMENT")) {
            copy(t, "SELECT x.* FROM " + t + " x JOIN person p ON p.id = x.person_id WHERE p.sheet_id = ?"
                    + (hasId(t) ? " ORDER BY x.id" : ""), r -> r.put("PERSON_ID", people.get(r.get("PERSON_ID"))),
                    sheetId);
        }
        copy("PERSON_PATRON", "SELECT * FROM person_patron WHERE sheet_id = ? ORDER BY id", r -> {
            r.put("SHEET_ID", toId);
            r.put("PERSON_ID", people.get(r.get("PERSON_ID")));
            r.put("PATRON_ID", people.get(r.get("PATRON_ID")));
        }, sheetId);

        // Pools, then their members (a member may itself be a pool).
        Map<Object, Object> pools = copy("POOL", "SELECT * FROM pool WHERE sheet_id = ? ORDER BY id",
                r -> r.put("SHEET_ID", toId), sheetId);
        copy("POOL_MEMBER", "SELECT m.* FROM pool_member m JOIN pool p ON p.id = m.pool_id WHERE p.sheet_id = ?"
                + " ORDER BY m.id", r -> {
                    r.put("POOL_ID", pools.get(r.get("POOL_ID")));
                    if (r.get("PERSON_ID") != null) {
                        r.put("PERSON_ID", people.get(r.get("PERSON_ID")));
                    }
                    if (r.get("MEMBER_POOL_ID") != null) {
                        r.put("MEMBER_POOL_ID", pools.get(r.get("MEMBER_POOL_ID")));
                    }
                }, sheetId);

        // Crews, then their members.
        Map<Object, Object> crews = copy("CREW", "SELECT * FROM crew WHERE sheet_id = ? ORDER BY id", r -> {
            r.put("SHEET_ID", toId);
            r.put("LEAD_ID", people.get(r.get("LEAD_ID")));
        }, sheetId);
        copy("CREW_MEMBER", "SELECT m.* FROM crew_member m JOIN crew c ON c.id = m.crew_id WHERE c.sheet_id = ?"
                + " ORDER BY m.id", r -> {
                    r.put("CREW_ID", crews.get(r.get("CREW_ID")));
                    r.put("PERSON_ID", people.get(r.get("PERSON_ID")));
                }, sheetId);

        // Periods, every one open.
        List<Map<String, Object>> periodRows = new ArrayList<>();
        copy("PERIOD", "SELECT * FROM period WHERE sheet_id = ? ORDER BY id", r -> {
            r.put("SHEET_ID", toId);
            r.put("CLOSED", false);
            r.put("CLOSED_TOTAL", null);
            r.put("SOFT_CLOSED", false);
            r.put("LOCKED", false);
            periodRows.add(r);
        }, sheetId);

        // Claims, numbered afresh.
        Map<Object, CloneNumber> numbers = renumber(sheetId, source, own.get("PERIOD_NUMBERING_FROM"),
                periodRows);
        Map<Object, Long> listSeqs = new HashMap<>();
        for (Map<String, Object> c : jdbc.queryForList(
                "SELECT id FROM claim WHERE sheet_id = ? ORDER BY list_seq, id", sheetId)) {
            listSeqs.put(c.get("ID"), jdbc.queryForObject("SELECT NEXT VALUE FOR claim_list_seq", Long.class));
        }
        Map<Object, String> byOldNumber = new HashMap<>();
        for (Map<String, Object> c : jdbc.queryForList(
                "SELECT id, claim_number FROM claim WHERE sheet_id = ? AND claim_number IS NOT NULL", sheetId)) {
            byOldNumber.put(c.get("CLAIM_NUMBER"), numbers.get(c.get("ID")).number());
        }
        Map<Object, Object> claims = copy("CLAIM", "SELECT * FROM claim WHERE sheet_id = ? ORDER BY id", r -> {
            Object old = r.get("ID");
            r.put("SHEET_ID", toId);
            r.put("PERSON_ID", people.get(r.get("PERSON_ID")));
            r.put("STATED", false);
            r.put("STATED_DUE", null);
            r.put("LOCKED_BY", null);
            r.put("LIST_SEQ", listSeqs.get(old));
            CloneNumber number = numbers.get(old);
            r.put("CLAIM_NUMBER", number == null ? null : number.number());
            r.put("NUMBER_SERIES", number == null ? null : number.series());
            r.put("NUMBER_SEQ", number == null ? null : number.seq());
            if (r.get("CORRECTS") != null) {
                r.put("CORRECTS", byOldNumber.getOrDefault(r.get("CORRECTS"), (String) r.get("CORRECTS")));
            }
            if (r.get("SPLIT_FROM") != null) {
                r.put("SPLIT_FROM", byOldNumber.getOrDefault(r.get("SPLIT_FROM"), (String) r.get("SPLIT_FROM")));
            }
        }, sheetId);
        // The clone's last number in each fiscal year, so its next one counts on from there.
        Map<String, Long> lastByYear = new HashMap<>();
        numbers.values().stream().filter(n -> n.series() == null).forEach(n -> {
            int dash = n.number().lastIndexOf('-');
            lastByYear.merge(n.number().substring(0, dash), Long.parseLong(n.number().substring(dash + 1)), Math::max);
        });
        lastByYear.forEach((fy, last) -> jdbc.update(
                "MERGE INTO sheet_fy_claim_number (sheet_id, fiscal_year, last_number) KEY (sheet_id, fiscal_year)"
                        + " VALUES (?, ?, ?)", toId, fy, last));
        copy("CLAIM_LOG", "SELECT * FROM claim_log WHERE sheet_id = ? ORDER BY id", r -> {
            r.put("SHEET_ID", toId);
            r.put("CLAIM_ID", claims.get(r.get("CLAIM_ID")));
        }, sheetId);
        copy("CLAIM_LINE", "SELECT * FROM claim_line WHERE sheet_id = ? ORDER BY id", r -> {
            r.put("SHEET_ID", toId);
            r.put("CLAIM_ID", claims.get(r.get("CLAIM_ID")));
        }, sheetId);
        copy("CLAIM_SHARE", "SELECT * FROM claim_share WHERE sheet_id = ? ORDER BY id", r -> {
            r.put("SHEET_ID", toId);
            r.put("CLAIM_ID", claims.get(r.get("CLAIM_ID")));
            r.put("PERSON_ID", people.get(r.get("PERSON_ID")));
        }, sheetId);

        events.publishEvent(new AuditEvent("SHEET_CLONE_MADE", sheetId, by, "to=" + toId));
        events.publishEvent(new AuditEvent("SHEET_CLONED", toId, by, "from=" + sheetId));
        RollupService.Snapshot figures = rollup.snapshot(toId);
        figures.people().values().forEach(f -> events.publishEvent(new AuditEvent("ROLLUP", toId, by,
                "person=" + f.name(), "claimed=" + f.claimed(), "due-total=" + f.dueTotal(),
                "overdue-total=" + f.overdueTotal())));
        events.publishEvent(new AuditEvent("TOTALS", toId, by, "claimed-total=" + figures.claimedTotal(),
                "due-total=" + figures.dueTotal(), "overdue-total=" + figures.overdueTotal()));
    }

    /** A claim's number in the clone: its series and place in it when numbered within a period, else none. */
    private record CloneNumber(String number, String series, Long seq) {
    }

    /**
     * The clone's number for each numbered claim of the sheet (by its id): given afresh in the order the
     * claims were opened — by the sheet's today when each was opened, then by the order they were added
     * (people in list order, each one's claims as added) — by the clone's own numbering.
     */
    private Map<Object, CloneNumber> renumber(String sheetId, Sheet source, Object numberingFrom,
            List<Map<String, Object>> periods) {
        LocalDate today = source.getToday();
        record Numbered(Object id, LocalDate opened, int order, LocalDate dueBy) {
        }
        List<Numbered> list = new ArrayList<>();
        int order = 0;
        for (Map<String, Object> c : jdbc.queryForList("SELECT c.id, c.claim_date, c.due_by,"
                + " (SELECT MIN(l.log_date) FROM claim_log l WHERE l.claim_id = c.id AND l.status = 'OPEN') AS opened_on"
                + " FROM claim c JOIN person p ON p.id = c.person_id"
                + " WHERE c.sheet_id = ? AND c.claim_number IS NOT NULL ORDER BY p.position, p.id, c.id", sheetId)) {
            Object opened = c.get("OPENED_ON") != null ? c.get("OPENED_ON") : c.get("CLAIM_DATE");
            list.add(new Numbered(c.get("ID"), toDate(opened), order++, toDate(c.get("DUE_BY"))));
        }
        list.sort(Comparator.comparing(Numbered::opened).thenComparingInt(Numbered::order));
        boolean byPeriod = numberingFrom != null && !today.isBefore(toDate(numberingFrom));
        Map<Object, CloneNumber> numbers = new LinkedHashMap<>();
        Map<String, Long> seqs = new HashMap<>();
        for (Numbered n : list) {
            if (byPeriod) {
                String series = periods.stream()
                        .filter(p -> !n.dueBy().isBefore(toDate(p.get("FROM_DATE")))
                                && !n.dueBy().isAfter(toDate(p.get("TO_DATE"))))
                        .sorted(Comparator.comparing(p -> toDate(p.get("FROM_DATE"))))
                        .map(p -> (String) p.get("NAME")).findFirst().orElse("X");
                long seq = seqs.merge(series, 1L, Long::sum);
                numbers.put(n.id(), new CloneNumber(series + "-" + seq, series, seq));
            } else {
                // Sheet-wide numbers count from 1 in each fiscal year of the due-by.
                String fy = source.fiscalYearOf(n.dueBy());
                long seq = seqs.merge("\u0000" + fy, 1L, Long::sum);
                numbers.put(n.id(), new CloneNumber(fy + "-" + seq, null, null));
            }
        }
        return numbers;
    }

    private static LocalDate toDate(Object v) {
        if (v instanceof LocalDate d) {
            return d;
        }
        if (v instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        return LocalDate.parse(v.toString().substring(0, 10));
    }

    private boolean hasId(String table) {
        return writableColumns(table).contains("ID");
    }

    /**
     * Copy every row the query selects into the same table, each changed by {@code change} first; a
     * table with an {@code ID} column has it given afresh. The old id to new id of each row copied.
     */
    private Map<Object, Object> copy(String table, String sql, Consumer<Map<String, Object>> change, Object... args) {
        boolean generated = hasId(table);
        Map<Object, Object> ids = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList(sql, args)) {
            Object old = row.get("ID");
            change.accept(row);
            Object id = insert(table, row, generated);
            if (generated) {
                ids.put(old, id);
            }
        }
        return ids;
    }

    /** Insert the row's writable columns (without its id when {@code generated}); the new id. */
    private Object insert(String table, Map<String, Object> row, boolean generated) {
        List<String> cols = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        for (String c : writableColumns(table)) {
            if (generated && "ID".equals(c)) {
                continue;
            }
            if (row.containsKey(c)) {
                cols.add(c);
                values.add(row.get(c));
            }
        }
        String sql = "INSERT INTO \"" + table + "\" (" + String.join(", ", cols.stream().map(c -> "\"" + c + "\"").toList())
                + ") VALUES (" + String.join(", ", cols.stream().map(c -> "?").toList()) + ")";
        if (!generated) {
            jdbc.update(sql, values.toArray());
            return null;
        }
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            var ps = con.prepareStatement(sql, new String[] { "ID" });
            for (int i = 0; i < values.size(); i++) {
                ps.setObject(i + 1, values.get(i));
            }
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }

    private final Map<String, List<String>> columns = new java.util.concurrent.ConcurrentHashMap<>();

    /** The table's columns that may be written (not computed from the others). */
    private List<String> writableColumns(String table) {
        return columns.computeIfAbsent(table, t -> jdbc.queryForList(
                "SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = SCHEMA() AND TABLE_NAME = ?"
                        + " AND (IS_GENERATED IS NULL OR IS_GENERATED <> 'ALWAYS') ORDER BY ORDINAL_POSITION",
                String.class, t).stream().map(c -> c.toUpperCase(Locale.ROOT)).toList());
    }
}
