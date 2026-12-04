package net.officefloor.hq.app.sheet;

import jakarta.persistence.EntityManager;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.asof.AsOfService;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimLogEntry;
import net.officefloor.hq.app.claims.ClaimLogRepository;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A steward clones the sheet to another id, one never used. The clone gets this sheet's today,
 * settings (its parent among them), roles, rates, holidays, void reasons, added and retired grades, templates, tags, people
 * (with their grades, terms, contacts, aliases, holds, retirements and patrons), pools, periods
 * (all open) and claims (with their status, frozen figures, dates, notes and logs). Each claim that
 * had a number takes the clone's next one, by the clone's own numbering, person by person in list
 * order and each person's in the order they were opened (by the sheet's today when each was
 * opened, then by the order they were added); a correction or a split keeps pointing at the claim it
 * named. Statements are not copied, so no claim is bound by one; nor are watches, delegations,
 * comments or retired numbers.
 *
 * The rows are copied table by table with every column they have, so a column a later change adds
 * comes along; only the columns that tie a row to its sheet, person, pool, period or claim — and
 * the ones the clone gives afresh — are set here.
 *
 * Not a steward: 403; no other sheet given: 400; this sheet's own id, or a sheet already used: 409.
 */
@Service
public class SheetCloneService {

    private final JdbcTemplate jdbc;
    private final EntityManager entityManager;
    private final SheetRepository sheets;
    private final SheetService sheetService;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final ClaimLogRepository log;
    private final ClaimService claimService;
    private final AccessService access;
    private final Rollup rollup;
    private final AsOfService asOf;
    private final Audit audit;

    public SheetCloneService(JdbcTemplate jdbc, EntityManager entityManager, SheetRepository sheets,
            SheetService sheetService, PersonRepository people, ClaimRepository claims, ClaimLogRepository log, ClaimService claimService,
            AccessService access, Rollup rollup, AsOfService asOf, Audit audit) {
        this.jdbc = jdbc;
        this.entityManager = entityManager;
        this.sheets = sheets;
        this.sheetService = sheetService;
        this.people = people;
        this.claims = claims;
        this.log = log;
        this.claimService = claimService;
        this.access = access;
        this.rollup = rollup;
        this.asOf = asOf;
        this.audit = audit;
    }

    /** Clones the sheet to the other id; returns that id. */
    @Transactional
    public String cloneSheet(String sheetId, String user, String toText) {
        access.refuseUnlessSteward(sheetId, user, "clone the sheet");
        String to = toText == null ? "" : toText.strip();
        if (to.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name the sheet to clone to");
        }
        if (to.equals(sheetId) || sheets.existsById(to)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the other sheet has been used already");
        }
        // this sheet stays as it is while it is copied
        sheetService.lock(sheetId);
        entityManager.flush();

        copySheet(sheetId, to);
        copy("sheet_setting", sheetId, row -> row.put("SHEET_ID", to));
        copy("setting_change", sheetId, row -> row.put("SHEET_ID", to));
        copy("sheet_role", sheetId, row -> row.put("SHEET_ID", to));
        Map<Long, Long> rateIds = copy("rate", sheetId, row -> row.put("SHEET_ID", to));
        copy("rate_version", sheetId, row -> {
            row.put("SHEET_ID", to);
            remap(row, "RATE_ID", rateIds);
        });
        copy("rate_change", sheetId, row -> row.put("SHEET_ID", to));
        copy("holiday", sheetId, row -> row.put("SHEET_ID", to));
        copy("void_reason", sheetId, row -> row.put("SHEET_ID", to));
        copy("grade_retired", sheetId, row -> row.put("SHEET_ID", to));
        copy("grade_added", sheetId, row -> row.put("SHEET_ID", to));
        copy("sheet_note", sheetId, row -> row.put("SHEET_ID", to));
        copy("claim_template", sheetId, row -> row.put("SHEET_ID", to));
        copy("sheet_tag", sheetId, row -> row.put("SHEET_ID", to));

        Map<Long, Long> personIds = copy("person", sheetId, row -> {
            row.put("SHEET_ID", to);
            row.put("VERSION", 0L);
        });
        String ofPerson = "person_id IN (SELECT id FROM person WHERE sheet_id = ?)";
        copyWhere("person_grade", ofPerson, sheetId, row -> remap(row, "PERSON_ID", personIds));
        copyWhere("person_terms", ofPerson, sheetId, row -> remap(row, "PERSON_ID", personIds));
        copyWhere("person_hold", ofPerson, sheetId, row -> remap(row, "PERSON_ID", personIds));
        copyWhere("person_retirement", ofPerson, sheetId, row -> remap(row, "PERSON_ID", personIds));
        copy("person_alias", sheetId, row -> {
            row.put("SHEET_ID", to);
            remap(row, "PERSON_ID", personIds);
        });
        copy("person_patron", sheetId, row -> {
            row.put("SHEET_ID", to);
            remap(row, "PERSON_ID", personIds);
            remap(row, "PATRON_ID", personIds);
        });

        Map<Long, Long> poolIds = copy("pool", sheetId, row -> row.put("SHEET_ID", to));
        copy("pool_member", sheetId, row -> {
            row.put("SHEET_ID", to);
            remap(row, "POOL_ID", poolIds);
            remap(row, "PERSON_ID", personIds);
            remap(row, "MEMBER_POOL_ID", poolIds);
        });
        Map<Long, Long> crewIds = copy("crew", sheetId, row -> {
            row.put("SHEET_ID", to);
            remap(row, "LEAD_PERSON_ID", personIds);
        });
        copy("crew_member", sheetId, row -> {
            row.put("SHEET_ID", to);
            remap(row, "CREW_ID", crewIds);
            remap(row, "PERSON_ID", personIds);
        });

        // every period arrives open and unlocked
        copy("period", sheetId, row -> {
            row.put("SHEET_ID", to);
            row.put("CLOSED", false);
            row.put("SOFT_CLOSED", false);
            row.put("CLOSED_TOTAL", null);
            row.put("LOCKED", false);
        });

        long lastClaimBefore = claims.lastId();
        // the claims arrive unbound, unlocked and without numbers (given below)
        Map<Long, Long> claimIds = copy("claim", sheetId, row -> {
            row.put("SHEET_ID", to);
            remap(row, "PERSON_ID", personIds);
            row.put("CLAIM_NUMBER", null);
            row.put("NUMBER_SERIES", null);
            row.put("NUMBER_SEQ", null);
            row.put("STATED", false);
            row.put("STATED_DUE", null);
            row.put("STATED_ON", null);
            row.put("LOCKED_BY", null);
            row.put("LOCKED_ON", null);
        });
        copy("claim_log", sheetId, row -> {
            row.put("SHEET_ID", to);
            remap(row, "CLAIM_ID", claimIds);
        });

        number(sheetId, to, claimIds);
        forwardOnly(to, claimIds, lastClaimBefore);

        audit.recordOnCommit("SHEET_CLONE_MADE sheet=" + sheetId + " by=" + user + " to=" + to);
        audit.recordOnCommit("SHEET_CLONED sheet=" + to + " by=" + user + " from=" + sheetId);
        rollup.recordAll(to, user);
        // the clone's state is kept for its as-of view from the start
        asOf.record(to);
        return to;
    }

    /**
     * Gives each cloned claim that had a number the clone's next one: person by person in list
     * order, each person's claims in the order they were opened. A correction or split naming a
     * claim's old number then names its new one.
     */
    private void number(String sheetId, String to, Map<Long, Long> claimIds) {
        Map<Long, Claim> originals = new HashMap<>();
        claims.findBySheetIdOrderByIdDesc(sheetId).forEach(c -> originals.put(c.getId(), c));
        Map<Long, List<ClaimLogEntry>> lines = new HashMap<>();
        for (ClaimLogEntry e : log.findBySheetIdOrderByIdAsc(sheetId)) {
            lines.computeIfAbsent(e.getClaimId(), id -> new ArrayList<>()).add(e);
        }
        Map<Long, Long> originalOf = new HashMap<>();
        claimIds.forEach((original, copy) -> originalOf.put(copy, original));

        Map<Long, List<Claim>> byPerson = new LinkedHashMap<>();
        List<Claim> cloned = claims.findBySheetIdOrderByIdDesc(to);
        for (Claim claim : cloned) {
            Claim original = originals.get(originalOf.get(claim.getId()));
            if (original != null && original.getNumber() != null) {
                byPerson.computeIfAbsent(claim.getPersonId(), id -> new ArrayList<>()).add(claim);
            }
        }
        Map<String, String> renumbered = new HashMap<>();
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(to)) {
            List<Claim> theirs = byPerson.getOrDefault(person.getId(), List.of());
            Map<Long, LocalDate> openedOn = new HashMap<>();
            for (Claim claim : theirs) {
                Claim original = originals.get(originalOf.get(claim.getId()));
                openedOn.put(claim.getId(),
                        ClaimLogEntry.openedOn(original, lines.getOrDefault(original.getId(), List.of())));
            }
            List<Claim> ordered = new ArrayList<>(theirs);
            ordered.sort(Comparator.comparing((Claim c) -> openedOn.get(c.getId()))
                    .thenComparing(c -> originalOf.get(c.getId())));
            for (Claim claim : ordered) {
                claimService.numberArrived(to, claim);
                claims.saveAndFlush(claim);
                renumbered.put(originals.get(originalOf.get(claim.getId())).getNumber(), claim.getNumber());
            }
        }
        for (Claim claim : cloned) {
            boolean changed = false;
            if (claim.getCorrects() != null && renumbered.containsKey(claim.getCorrects())) {
                claim.setCorrects(renumbered.get(claim.getCorrects()));
                changed = true;
            }
            if (claim.getSplitFrom() != null && renumbered.containsKey(claim.getSplitFrom())) {
                claim.setSplitFrom(renumbered.get(claim.getSplitFrom()));
                changed = true;
            }
            if (changed) {
                claims.save(claim);
            }
        }
        claims.flush();
    }

    /** Copies the sheet's own row (and its parent) to the other id, naming this sheet as its source: made now, with no claim numbered yet. */
    private void copySheet(String sheetId, String to) {
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM sheet WHERE id = ?", sheetId);
        row.put("ID", to);
        row.put("CREATED_AT", Timestamp.from(Instant.now()));
        row.put("LAST_CLAIM_NUMBER", 0L);
        row.put("ARCHIVED", false);
        try {
            insert("sheet", row, false);
        } catch (DuplicateKeyException raced) {
            // another user used the other sheet at the same moment
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the other sheet has been used already");
        }
        for (String parent : jdbc.queryForList("SELECT parent_id FROM sheet_parent WHERE child_id = ?",
                String.class, sheetId)) {
            jdbc.update("INSERT INTO sheet_parent (child_id, parent_id) VALUES (?, ?)", to, parent);
        }
        // the clone takes the rates of the sheet it was cloned from when it and its parents have none
        jdbc.update("INSERT INTO sheet_source (child_id, source_id) VALUES (?, ?)", to, sheetId);
    }

    /** Copies the table's rows of the sheet (by its sheet_id); returns each copied row's new id by its old one. */
    /**
     * Points each forward-only rate of the clone (rate and rate_change) at the clone's claims: the
     * claims copied from ones there were when it was saved keep not taking it, every other one does.
     */
    private void forwardOnly(String to, Map<Long, Long> claimIds, long lastClaimBefore) {
        for (String table : List.of("rate", "rate_change")) {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT id, forward_after FROM " + table + " WHERE sheet_id = ? AND forward_after IS NOT NULL", to)) {
                long after = ((Number) row.get("FORWARD_AFTER")).longValue();
                long mapped = claimIds.entrySet().stream()
                        .filter(e -> e.getKey() <= after)
                        .mapToLong(Map.Entry::getValue)
                        .max().orElse(lastClaimBefore);
                jdbc.update("UPDATE " + table + " SET forward_after = ? WHERE id = ?", mapped, row.get("ID"));
            }
        }
    }

    private Map<Long, Long> copy(String table, String sheetId, Consumer<Map<String, Object>> change) {
        return copyWhere(table, "sheet_id = ?", sheetId, change);
    }

    /** Copies the table's rows picked by the condition (one parameter: the sheet id), oldest first. */
    private Map<Long, Long> copyWhere(String table, String where, String sheetId,
            Consumer<Map<String, Object>> change) {
        Map<Long, Long> ids = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT * FROM " + table + " WHERE " + where + " ORDER BY id", sheetId)) {
            Long old = ((Number) row.remove("ID")).longValue();
            change.accept(row);
            ids.put(old, insert(table, row, true));
        }
        return ids;
    }

    /** Points the row's reference at the copy of what it referred to (a null reference stays null). */
    private static void remap(Map<String, Object> row, String column, Map<Long, Long> ids) {
        Object old = row.get(column);
        if (old != null) {
            row.put(column, ids.get(((Number) old).longValue()));
        }
    }

    /** Inserts the row; returns its generated id when {@code generated}. */
    private Long insert(String table, Map<String, Object> row, boolean generated) {
        List<String> columns = new ArrayList<>(row.keySet());
        String sql = "INSERT INTO " + table + " (" + String.join(", ", columns) + ") VALUES ("
                + String.join(", ", columns.stream().map(c -> "?").toList()) + ")";
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = generated ? con.prepareStatement(sql, new String[] { "ID" })
                    : con.prepareStatement(sql);
            for (int i = 0; i < columns.size(); i++) {
                ps.setObject(i + 1, row.get(columns.get(i)));
            }
            return ps;
        }, keys);
        return generated ? keys.getKey().longValue() : null;
    }
}
