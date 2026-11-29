package net.officefloor.hq.app.sheet;

import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Cloning a sheet to another id: a steward only, and only to an id never used (no sheet with it has been loaded).
 * The clone gets the sheet's today, settings (its parent included), roles, the grades it added, rates, holidays, void reasons, templates,
 * people (with their grades, holds, retirements, aliases and patrons), pools, crews, periods (all open) and claims (with their
 * status, frozen figures, dates, notes, tags, logs and comments). Statements are not copied, so no claim of the clone is
 * bound to a statement. The claims are numbered afresh by the clone's own numbering, in the order the originals were
 * opened: by the sheet's today when each was opened, then by the order they were added.
 */
@Service
public class SheetCloneService {

    /** Columns the store fills itself on insert: never copied. */
    private static final Set<String> GENERATED = Set.of("ID", "NAME_KEY", "ALIAS_KEY", "LISTED");

    private final SheetRepository sheets;
    private final SheetService sheetService;
    private final SettingService settings;
    private final ClaimRepository claims;
    private final ClaimService claimService;
    private final Rollup rollup;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    public SheetCloneService(SheetRepository sheets, SheetService sheetService, SettingService settings,
                             ClaimRepository claims, ClaimService claimService, Rollup rollup, JdbcTemplate jdbc,
                             ApplicationEventPublisher events) {
        this.sheets = sheets;
        this.sheetService = sheetService;
        this.settings = settings;
        this.claims = claims;
        this.claimService = claimService;
        this.rollup = rollup;
        this.jdbc = jdbc;
        this.events = events;
    }

    /** Clone sheet {@code from} to the never-used id {@code to}. Refused (403) for anyone but a steward, and (409) when
     *  {@code to} has been used; a refusal writes nothing. */
    @Transactional
    public Sheet cloneTo(String from, String to, String user) {
        Sheet source = sheetService.load(from, user);
        sheets.lockById(from);
        if (settings.roleOf(from, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward may clone the sheet");
        }
        if (to.equals(from) || sheets.existsById(to)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet " + to + " has been used");
        }
        sheets.saveAndFlush(new Sheet(to, user, Instant.now(), source.getToday()));

        copySettings(from, to);
        Map<Long, Long> people = copyPeople(from, to);
        copyPools(from, to, people);
        copyCrews(from, to, people);
        copyPeriods(from, to);
        Map<Long, Long> claimIds = copyClaims(from, to, people);
        renumber(from, to, people, claimIds);

        events.publishEvent(new SheetCloneMade(from, user, to));
        events.publishEvent(new SheetCloned(to, user, from));
        rollup.auditAll(to, user);
        return sheets.findById(to).orElseThrow();
    }

    private void copySettings(String from, String to) {
        jdbc.update("insert into sheet_setting (sheet_id, setting_key, setting_value)"
                + " select ?, setting_key, setting_value from sheet_setting where sheet_id = ?", to, from);
        jdbc.update("insert into sheet_setting_dated (sheet_id, setting_key, from_date, setting_value)"
                + " select ?, setting_key, from_date, setting_value from sheet_setting_dated where sheet_id = ?", to, from);
        jdbc.update("insert into policy_version (sheet_id, number, setting_key, from_date, setting_value)"
                + " select ?, number, setting_key, from_date, setting_value from policy_version where sheet_id = ?", to, from);
        jdbc.update("insert into sheet_role (sheet_id, user_name, role)"
                + " select ?, user_name, role from sheet_role where sheet_id = ?", to, from);
        jdbc.update("insert into sheet_parent (child_id, parent_id)"
                + " select ?, parent_id from sheet_parent where child_id = ?", to, from);
        // the clone falls back on the sheet it was cloned from for a rate neither it nor its parents have
        jdbc.update("insert into sheet_source (clone_id, source_id) values (?, ?)", to, from);
        Map<Long, Long> rates = copyRows("rate", "sheet_id = ?", from, r -> r.put("SHEET_ID", to));
        copyRows("rate_version", "rate_id in (select id from rate where sheet_id = ?)", from,
                r -> mapId(r, "RATE_ID", rates));
        copyRows("sheet_grade", "sheet_id = ?", from, r -> r.put("SHEET_ID", to));
        copyRows("holiday", "sheet_id = ?", from, r -> r.put("SHEET_ID", to));
        copyRows("void_reason", "sheet_id = ?", from, r -> r.put("SHEET_ID", to));
        copyRows("claim_template", "sheet_id = ?", from, r -> r.put("SHEET_ID", to));
        copyRows("sheet_tag", "sheet_id = ?", from, r -> r.put("SHEET_ID", to));
    }

    private Map<Long, Long> copyPeople(String from, String to) {
        Map<Long, Long> people = copyRows("person", "sheet_id = ?", from, r -> {
            r.put("SHEET_ID", to);
            r.put("ORIGIN_SHEET", null);
        });
        String ofSheet = "person_id in (select id from person where sheet_id = ?)";
        copyRows("person_grade", ofSheet, from, r -> mapId(r, "PERSON_ID", people));
        copyRows("person_terms", ofSheet, from, r -> mapId(r, "PERSON_ID", people));
        copyRows("person_hold", ofSheet, from, r -> mapId(r, "PERSON_ID", people));
        copyRows("person_retirement", ofSheet, from, r -> mapId(r, "PERSON_ID", people));
        copyRows("person_alias", "sheet_id = ?", from, r -> {
            r.put("SHEET_ID", to);
            mapId(r, "PERSON_ID", people);
        });
        copyRows("person_patron", "sheet_id = ?", from, r -> {
            r.put("SHEET_ID", to);
            mapId(r, "PERSON_ID", people);
            mapId(r, "PATRON_ID", people);
        });
        return people;
    }

    private void copyPools(String from, String to, Map<Long, Long> people) {
        Map<Long, Long> pools = copyRows("pool", "sheet_id = ?", from, r -> r.put("SHEET_ID", to));
        copyRows("pool_member", "sheet_id = ?", from, r -> {
            r.put("SHEET_ID", to);
            mapId(r, "POOL_ID", pools);
            mapId(r, "PERSON_ID", people);
            mapId(r, "MEMBER_POOL_ID", pools);
        });
    }

    private void copyCrews(String from, String to, Map<Long, Long> people) {
        Map<Long, Long> crews = copyRows("crew", "sheet_id = ?", from, r -> {
            r.put("SHEET_ID", to);
            mapId(r, "LEAD_ID", people);
        });
        copyRows("crew_member", "sheet_id = ?", from, r -> {
            r.put("SHEET_ID", to);
            mapId(r, "CREW_ID", crews);
            mapId(r, "PERSON_ID", people);
        });
    }

    private void copyPeriods(String from, String to) {
        copyRows("period", "sheet_id = ?", from, r -> {
            r.put("SHEET_ID", to);
            r.put("CLOSED", false);
            r.put("SOFT_CLOSED", false);
            r.put("CLOSED_TOTAL", null);
        });
    }

    /** Copy the claims, in the order they are listed (so the clone lists them alike), then their logs, comments and lines. */
    private Map<Long, Long> copyClaims(String from, String to, Map<Long, Long> people) {
        Map<Long, Long> claimIds = copyRows("claim", "sheet_id = ?", "listed", from, r -> {
            r.put("SHEET_ID", to);
            mapId(r, "PERSON_ID", people);
            r.put("CLAIM_NUMBER", null);
            r.put("NUMBER_LABEL", null);
            r.put("NUMBER_SEQ", null);
            r.put("NUMBER_IN_SEQ", null);
            r.put("STATED", false);
            r.put("STATED_DUE", null);
            r.put("SETTLE_BATCH", null);
            r.put("LOCKED_BY", null);
            r.put("LOCKED_ON", null);
        });
        copyRows("claim_log", "sheet_id = ?", from, r -> {
            r.put("SHEET_ID", to);
            mapId(r, "CLAIM_ID", claimIds);
        });
        copyRows("claim_comment", "sheet_id = ?", from, r -> {
            r.put("SHEET_ID", to);
            mapId(r, "CLAIM_ID", claimIds);
        });
        copyRows("claim_line", "sheet_id = ?", from, r -> {
            r.put("SHEET_ID", to);
            mapId(r, "CLAIM_ID", claimIds);
        });
        return claimIds;
    }

    /** Number afresh, by the clone's numbering, every claim the original had numbered: in the order the originals were
     *  opened (the sheet's today then), then in the order they were added (their people as listed, each person's claims
     *  oldest first). The numbers a claim names (the claim it corrects, the claim it was split from) follow. */
    private void renumber(String from, String to, Map<Long, Long> people, Map<Long, Long> claimIds) {
        Map<Long, LocalDate> openedOn = new HashMap<>();
        jdbc.query("select claim_id, status, on_date from claim_log where sheet_id = ? order by id", rs -> {
            long id = rs.getLong(1);
            String status = rs.getString(2);
            if (!openedOn.containsKey(id) && !ClaimStatus.DRAFT.name().equals(status)) {
                openedOn.put(id, rs.getDate(3).toLocalDate());
            }
        }, from);
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Long> listed = jdbc.queryForList(
                "select id from person where sheet_id = ? order by position, id", Long.class, from);
        for (int i = 0; i < listed.size(); i++) personOrder.put(listed.get(i), i);

        List<Claim> originals = new ArrayList<>(claims.findBySheetIdOrderByIdDesc(from).stream()
                .filter(c -> c.getNumber() != null).toList());
        originals.sort(Comparator
                .comparing((Claim c) -> openedOn.getOrDefault(c.getId(), c.getDate()))
                .thenComparing(c -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE))
                .thenComparing(Claim::getId));

        Map<String, String> numbers = new HashMap<>();
        for (Claim original : originals) {
            Claim c = claims.findById(claimIds.get(original.getId())).orElseThrow();
            claimService.numberTransferred(to, c);
            claims.saveAndFlush(c);
            numbers.put(original.getNumber(), c.getNumber());
        }
        for (Claim c : claims.findBySheetIdOrderByIdDesc(to)) {
            boolean changed = false;
            if (c.getCorrects() != null && numbers.containsKey(c.getCorrects())) {
                c.setCorrects(numbers.get(c.getCorrects()));
                changed = true;
            }
            if (c.getSplitFrom() != null && numbers.containsKey(c.getSplitFrom())) {
                c.setSplitFrom(numbers.get(c.getSplitFrom()));
                changed = true;
            }
            if (changed) claims.save(c);
        }
        claims.flush();
    }

    private static void mapId(Map<String, Object> row, String column, Map<Long, Long> ids) {
        Object old = row.get(column);
        if (old != null) row.put(column, ids.get(((Number) old).longValue()));
    }

    private Map<Long, Long> copyRows(String table, String where, String from, Consumer<Map<String, Object>> change) {
        return copyRows(table, where, "id", from, change);
    }

    /** Copy the rows of {@code table} matching {@code where} (bound to {@code from}), in {@code order}, each changed by
     *  {@code change} before it is inserted; the new id of each row by its old id. */
    private Map<Long, Long> copyRows(String table, String where, String order, String from,
                                     Consumer<Map<String, Object>> change) {
        Map<Long, Long> ids = new LinkedHashMap<>();
        for (Map<String, Object> found : jdbc.queryForList(
                "select * from " + table + " where " + where + " order by " + order + ", id", from)) {
            Map<String, Object> row = new LinkedHashMap<>();
            found.forEach((k, v) -> row.put(k.toUpperCase(java.util.Locale.ROOT), v));
            Long oldId = ((Number) row.get("ID")).longValue();
            change.accept(row);
            List<String> columns = row.keySet().stream().filter(c -> !GENERATED.contains(c)).toList();
            String sql = "insert into " + table + " (" + String.join(", ", columns) + ") values ("
                    + String.join(", ", columns.stream().map(c -> "?").toList()) + ")";
            GeneratedKeyHolder key = new GeneratedKeyHolder();
            jdbc.update(con -> {
                PreparedStatement ps = con.prepareStatement(sql, new String[] {"ID"});
                for (int i = 0; i < columns.size(); i++) ps.setObject(i + 1, row.get(columns.get(i)));
                return ps;
            }, key);
            ids.put(oldId, key.getKey().longValue());
        }
        return ids;
    }
}
