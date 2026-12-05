package net.officefloor.hq.app.history;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.rate.RateChain;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A sheet as it stood at the end of a date, rebuilt from the change journal: every change made
 * while the sheet's today was on or before that date counts, every later change does not.
 */
@Service
public class SheetHistory {

    /** The rows that existed as of the date: the people and the claims (by id). */
    public record AsOf(LocalDate date, Set<Long> people, Set<Long> claims) {
    }

    /** A journalled table and the columns that identify its rows (none: the whole row does). */
    private record Table(String name, List<String> key) {
    }

    private static final Table SHEET = new Table("SHEET", List.of("ID"));
    private static final Table PERSON = new Table("PERSON", List.of("ID"));
    private static final Table CLAIM = new Table("CLAIM", List.of("ID"));
    private static final Table PERIOD = new Table("PERIOD", List.of("ID"));
    private static final Table RATE = new Table("RATE", List.of("ID"));
    private static final Table SETTING = new Table("SHEET_SETTING", List.of());
    private static final Table POLICY_VERSION = new Table("SHEET_POLICY_VERSION", List.of("SHEET_ID", "NUMBER"));
    private static final Table GRADE = new Table("PERSON_GRADE", List.of());
    private static final Table TERMS = new Table("PERSON_TERMS", List.of());
    private static final Table HOLD = new Table("PERSON_HOLD", List.of("PERSON_ID", "POSITION"));
    private static final Table PAST_RETIREMENT = new Table("PERSON_PAST_RETIREMENT", List.of("PERSON_ID", "POSITION"));
    private static final Table ALIAS = new Table("PERSON_ALIAS", List.of("PERSON_ID", "POSITION"));
    private static final Table PERIOD_TOTAL = new Table("PERIOD_PERSON_TOTAL", List.of("PERIOD_ID", "PERSON_ID"));
    private static final Table PERIOD_CARRIED = new Table("PERIOD_PERSON_CARRIED", List.of("PERIOD_ID", "PERSON_ID"));
    private static final Table PERIOD_POOL_CUT = new Table("PERIOD_POOL_CUT", List.of("PERIOD_ID", "MEMBER_KEY"));
    private static final Table PERIOD_OPENING = new Table("PERIOD_PERSON_OPENING", List.of("PERIOD_ID", "PERSON_ID"));

    private static final Table STATEMENT = new Table("STATEMENT", List.of("ID"));
    private static final Table CLAIM_LOG = new Table("CLAIM_LOG", List.of("ID"));
    private static final Table CLAIM_COMMENT = new Table("CLAIM_COMMENT", List.of("ID"));
    private static final Table CLAIM_LINE = new Table("CLAIM_LINE", List.of("ID"));
    private static final Table CLAIM_SHARE = new Table("CLAIM_SHARE", List.of("ID"));
    private static final Table PATRON = new Table("PERSON_PATRON", List.of("ID"));
    private static final Table WATCH = new Table("PERSON_WATCH", List.of("ID"));
    private static final Table ROLE = new Table("SHEET_ROLE", List.of("SHEET_ID", "USER_NAME"));
    private static final Table DELEGATION = new Table("DELEGATION", List.of("ID"));
    private static final Table RETIRED_NUMBER = new Table("CLAIM_NUMBER_RETIRED", List.of("ID"));
    private static final Table POOL = new Table("POOL", List.of("ID"));
    private static final Table POOL_MEMBER = new Table("POOL_MEMBER", List.of("ID"));
    private static final Table SNAPSHOT = new Table("PERSON_SNAPSHOT", List.of("ID"));
    private static final Table CREW = new Table("CREW", List.of("ID"));
    private static final Table CREW_MEMBER = new Table("CREW_MEMBER", List.of("ID"));

    private static final List<Table> TABLES = List.of(SHEET, PERSON, CLAIM, PERIOD, RATE, SETTING, POLICY_VERSION, GRADE, TERMS, HOLD,
            PAST_RETIREMENT, ALIAS, PERIOD_TOTAL, PERIOD_CARRIED, PERIOD_POOL_CUT, PERIOD_OPENING, STATEMENT, CLAIM_LOG, CLAIM_COMMENT, CLAIM_LINE, CLAIM_SHARE, PATRON, WATCH, ROLE, DELEGATION, RETIRED_NUMBER,
            POOL, POOL_MEMBER, SNAPSHOT, CREW, CREW_MEMBER);

    /** The tables nothing else refers to: replaced outright by their rows as of the date. */
    private static final List<Table> LEAVES = List.of(RATE, SETTING, POLICY_VERSION, GRADE, TERMS, HOLD, PAST_RETIREMENT, ALIAS, PERIOD_TOTAL, PERIOD_CARRIED, PERIOD_POOL_CUT, PERIOD_OPENING, STATEMENT, CLAIM_LOG,
            CLAIM_COMMENT, CLAIM_LINE, CLAIM_SHARE, PATRON, WATCH, ROLE, DELEGATION, RETIRED_NUMBER, POOL_MEMBER, SNAPSHOT, CREW_MEMBER);

    /** The setting key of the parent sheet, kept as it is now in every as-of view. */
    private static final String PARENT_KEY = net.officefloor.hq.app.sheet.Sheet.PARENT;

    /** The setting keys of the grades added to the sheet (a LIKE pattern), kept as they are now in every as-of view. */
    private static final String GRADE_ADDED_KEYS = net.officefloor.hq.app.sheet.Sheet.gradeAddedKey("") + "%";

    /** Whether a setting key is one kept as it is now in every as-of view: the parent, or an added grade. */
    private static boolean kept(Object key) {
        return key != null && (PARENT_KEY.equals(key)
                || key.toString().startsWith(net.officefloor.hq.app.sheet.Sheet.gradeAddedKey("")));
    }

    private final JdbcTemplate jdbc;
    /** Reads that put a sheet back as of a date run one at a time per sheet: each rewrites the same rows before rolling back. */
    private final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.locks.ReentrantLock> locks =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** The lock held while the sheet's rows are put back as of a date (in a transaction then rolled back). */
    public java.util.concurrent.locks.ReentrantLock lockFor(String sheetId) {
        return locks.computeIfAbsent(sheetId, k -> new java.util.concurrent.locks.ReentrantLock());
    }

    public SheetHistory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Put the sheet's stored rows back as they stood at the end of {@code date}, with that date as
     * the sheet's today, within the current transaction. Only for a transaction that is then rolled
     * back: the figures read in it are the figures as of the date. A person or claim added later is
     * removed; the returned {@link AsOf} says which existed then.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AsOf restore(String sheetId, LocalDate date) {
        // The rows put back are journalled by the trigger like any change: those lines are dropped
        // once done, so a later restore in the same transaction replays only the sheet's real changes.
        Long journalledBefore = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM change_journal", Long.class);
        Map<String, List<String>> columns = new LinkedHashMap<>();
        for (Table t : TABLES) {
            columns.put(t.name(), jdbc.execute((ConnectionCallback<List<String>>) c -> JournalRows.columns(c, t.name())));
        }
        Map<String, List<Object[]>> rows = replay(sheetId, date, columns);
        if (rows.get(SHEET.name()).isEmpty()) {
            // Every change to the sheet's own row came later (it was made before its today was moved
            // back): it stood then as it was first stored, before any of those changes.
            List<Object[]> first = jdbc.query(
                    "SELECT new_row FROM change_journal WHERE sheet_id = ? AND table_name = ? AND old_row IS NULL"
                            + " ORDER BY id FETCH FIRST 1 ROWS ONLY",
                    (rs, i) -> JournalRows.read(rs.getBytes(1)), sheetId, SHEET.name());
            rows.get(SHEET.name()).addAll(first);
        }

        // Rows nothing else refers to are replaced outright.
        jdbc.update("DELETE FROM period_person_total WHERE period_id IN (SELECT id FROM period WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM period_person_carried WHERE period_id IN (SELECT id FROM period WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM period_pool_cut WHERE period_id IN (SELECT id FROM period WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM period_person_opening WHERE period_id IN (SELECT id FROM period WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM person_hold WHERE person_id IN (SELECT id FROM person WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM person_past_retirement WHERE person_id IN (SELECT id FROM person WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM person_alias WHERE person_id IN (SELECT id FROM person WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM person_terms WHERE person_id IN (SELECT id FROM person WHERE sheet_id = ?)", sheetId);
        jdbc.update("DELETE FROM person_grade WHERE person_id IN (SELECT id FROM person WHERE sheet_id = ?)", sheetId);
        // The parent sheet is not dated: the sheet keeps the parent it names now, whatever the date.
        // Nor are the grades added to it: it has them all in every as-of view.
        jdbc.update("DELETE FROM sheet_setting WHERE sheet_id = ? AND setting_key <> ? AND setting_key NOT LIKE ?",
                sheetId, PARENT_KEY, GRADE_ADDED_KEYS);
        for (Table t : List.of(RATE, POLICY_VERSION, STATEMENT, CLAIM_LOG, CLAIM_COMMENT, CLAIM_LINE, CLAIM_SHARE, PATRON, WATCH, ROLE, DELEGATION, RETIRED_NUMBER, POOL_MEMBER, SNAPSHOT, CREW_MEMBER)) {
            jdbc.update("DELETE FROM " + t.name() + " WHERE sheet_id = ?", sheetId);
        }

        // The claims, people and periods added later did not exist then: they go first, so that
        // nothing they hold (a name, a number) stands in the way of the rows put back.
        Set<Long> people = ids(rows.get(PERSON.name()), columns.get(PERSON.name()));
        Set<Long> claims = ids(rows.get(CLAIM.name()), columns.get(CLAIM.name()));
        Set<Long> periods = ids(rows.get(PERIOD.name()), columns.get(PERIOD.name()));
        deleteMissing("claim", sheetId, claims);
        deleteMissing("person", sheetId, people);
        deleteMissing("period", sheetId, periods);
        deleteMissing("pool", sheetId, ids(rows.get(POOL.name()), columns.get(POOL.name())));
        deleteMissing("crew", sheetId, ids(rows.get(CREW.name()), columns.get(CREW.name())));

        // Rows others refer to are put back in place.
        for (Table t : List.of(SHEET, PERSON, CLAIM, PERIOD, POOL, CREW)) {
            for (Object[] row : rows.get(t.name())) {
                merge(t, columns.get(t.name()), row);
            }
        }
        for (Table t : LEAVES) {
            for (Object[] row : rows.get(t.name())) {
                if (t == SETTING && kept(row[columns.get(t.name()).indexOf("SETTING_KEY")])) {
                    continue;
                }
                insert(t, columns.get(t.name()), row);
            }
        }
        jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", date, sheetId);
        for (String touched : restoreAncestorRates(sheetId, date, columns)) {
            jdbc.update("DELETE FROM change_journal WHERE sheet_id = ? AND id > ?", touched, journalledBefore);
        }
        return new AsOf(date, people, claims);
    }

    /**
     * Put back, as they stood at the end of {@code date}, the rates of the ancestors the sheet falls
     * back to (its parent, the parent's parent, ... up to {@link RateChain#LEVELS} up, then the sheet it
     * was cloned from and its own the same way), so the rates
     * read as of the date are those of the date on every level. Returns the sheet and the ancestors
     * whose rows were put back.
     */
    private Set<String> restoreAncestorRates(String sheetId, LocalDate date, Map<String, List<String>> columns) {
        Set<String> seen = new java.util.LinkedHashSet<>();
        String base = sheetId;
        while (base != null && !base.isBlank() && seen.add(base)) {
            if (!base.equals(sheetId)) {
                restoreRates(base, date, columns);
            }
            String at = base;
            for (int level = 1; level <= RateChain.LEVELS; level++) {
                List<String> parents = jdbc.queryForList(
                        "SELECT setting_value FROM sheet_setting WHERE sheet_id = ? AND setting_key = ? AND from_date IS NULL",
                        String.class, at, PARENT_KEY);
                String parent = parents.isEmpty() ? null : parents.get(0);
                if (parent == null || parent.isBlank() || !seen.add(parent)) {
                    break;
                }
                restoreRates(parent, date, columns);
                at = parent;
            }
            List<String> sources = jdbc.queryForList("SELECT cloned_from FROM sheet WHERE id = ?", String.class, base);
            base = sources.isEmpty() ? null : sources.get(0);
        }
        return seen;
    }

    /** Put back the sheet's rates as they stood at the end of {@code date}. */
    private void restoreRates(String sheetId, LocalDate date, Map<String, List<String>> columns) {
        List<Object[]> rates = replay(sheetId, date, columns).get(RATE.name());
        jdbc.update("DELETE FROM rate WHERE sheet_id = ?", sheetId);
        for (Object[] row : rates) {
            insert(RATE, columns.get(RATE.name()), row);
        }
    }

    /** Each table's rows for the sheet after the journal's changes made on or before the date, in order. */
    private Map<String, List<Object[]>> replay(String sheetId, LocalDate date, Map<String, List<String>> columns) {
        Map<String, List<Object[]>> rows = new LinkedHashMap<>();
        for (Table t : TABLES) {
            rows.put(t.name(), new ArrayList<>());
        }
        Map<String, Table> byName = TABLES.stream().collect(Collectors.toMap(Table::name, t -> t));
        jdbc.query("SELECT table_name, old_row, new_row FROM change_journal WHERE sheet_id = ? AND made_on <= ? ORDER BY id",
                rs -> {
                    Table t = byName.get(rs.getString(1));
                    if (t == null) {
                        return;
                    }
                    apply(rows.get(t.name()), t, columns.get(t.name()), JournalRows.read(rs.getBytes(2)),
                            JournalRows.read(rs.getBytes(3)));
                }, sheetId, date);
        return rows;
    }

    /** Apply one journalled change: an insert adds the row, a delete removes it, an update replaces it (or adds it, when the row it changed came later). */
    private static void apply(List<Object[]> rows, Table t, List<String> columns, Object[] before, Object[] after) {
        int at = -1;
        if (before != null) {
            List<Object> key = key(t, columns, before);
            for (int i = 0; i < rows.size(); i++) {
                if (key(t, columns, rows.get(i)).equals(key)) {
                    at = i;
                    break;
                }
            }
        }
        if (after == null) {
            if (at >= 0) {
                rows.remove(at);
            }
        } else if (at >= 0) {
            rows.set(at, after);
        } else {
            rows.add(after);
        }
    }

    private static List<Object> key(Table t, List<String> columns, Object[] row) {
        if (t.key().isEmpty()) {
            return Arrays.asList(row);
        }
        List<Object> key = new ArrayList<>();
        for (String c : t.key()) {
            key.add(row[columns.indexOf(c)]);
        }
        return key;
    }

    /** Remove the sheet's rows of the table whose ids are not among those that existed as of the date. */
    private void deleteMissing(String table, String sheetId, Set<Long> existed) {
        for (Long id : jdbc.queryForList("SELECT id FROM " + table + " WHERE sheet_id = ? ORDER BY id DESC", Long.class,
                sheetId)) {
            if (!existed.contains(id)) {
                jdbc.update("DELETE FROM " + table + " WHERE id = ?", id);
            }
        }
    }

    private void merge(Table t, List<String> columns, Object[] row) {
        jdbc.update("MERGE INTO " + t.name() + " (" + String.join(", ", columns) + ") KEY ("
                + String.join(", ", t.key()) + ") VALUES (" + placeholders(columns.size()) + ")", row);
    }

    private void insert(Table t, List<String> columns, Object[] row) {
        jdbc.update("INSERT INTO " + t.name() + " (" + String.join(", ", columns) + ") VALUES ("
                + placeholders(columns.size()) + ")", row);
    }

    private static String placeholders(int n) {
        return String.join(", ", Collections.nCopies(n, "?"));
    }

    private static Set<Long> ids(List<Object[]> rows, List<String> columns) {
        int id = columns.indexOf("ID");
        Set<Long> ids = new HashSet<>();
        for (Object[] row : rows) {
            ids.add(((Number) row[id]).longValue());
        }
        return ids;
    }
}
