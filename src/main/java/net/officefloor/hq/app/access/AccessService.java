package net.officefloor.hq.app.access;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.PolicyVersion;
import net.officefloor.hq.app.sheet.PolicyVersionRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetParent;
import net.officefloor.hq.app.sheet.SheetParentRepository;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's roles and settings: its clerk limit, which with the roles decides who may settle what, and its floor. */
@Service
public class AccessService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;
    private final DelegationRepository delegations;
    private final SheetParentRepository parents;
    private final SheetRepository sheetRows;
    private final PolicyVersionRepository policyVersions;
    private final ClaimRepository claims;

    public AccessService(SheetRoleRepository roles, SheetService sheets, EntityManager entityManager,
            ApplicationEventPublisher events, RollupService rollup, DelegationRepository delegations,
            SheetParentRepository parents, SheetRepository sheetRows, PolicyVersionRepository policyVersions, ClaimRepository claims) {
        this.policyVersions = policyVersions;
        this.claims = claims;
        this.parents = parents;
        this.sheetRows = sheetRows;
        this.rollup = rollup;
        this.delegations = delegations;
        this.roles = roles;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<SheetRole> roles(String sheetId) {
        sheets.get(sheetId);
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /**
     * The role the user acts in on the sheet: a steward while a delegation to them is in force on the
     * sheet's today, else the role given them (clerk unless given another).
     */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        Role given = givenRoleOf(sheetId, user);
        if (given != Role.steward && delegation(sheetId, user) != null) {
            return Role.steward;
        }
        return given;
    }

    /** The role given the user on the sheet, ignoring delegations: clerk unless given another. */
    @Transactional(readOnly = true)
    public Role givenRoleOf(String sheetId, String user) {
        return roles.findById(new SheetRole.Key(sheetId, user.strip())).map(SheetRole::getRole).orElse(Role.clerk);
    }

    /** The sheet's delegations, in the order they were made. */
    @Transactional(readOnly = true)
    public List<Delegation> delegations(String sheetId) {
        sheets.get(sheetId);
        return delegations.findBySheetIdOrderByIdAsc(sheetId);
    }

    /**
     * The delegation in force for the user on the sheet's today (the latest made, when more than one
     * is), or null when none is or the sheet does not exist.
     */
    @Transactional(readOnly = true)
    public Delegation delegation(String sheetId, String user) {
        if (sheetId == null || user == null) {
            return null;
        }
        LocalDate today;
        try {
            today = sheets.today(sheetId);
        } catch (ResponseStatusException noSheet) {
            return null;
        }
        return delegations.findBySheetIdAndUserNameOrderByIdDesc(sheetId, user.strip()).stream()
                .filter(d -> d.covers(today)).findFirst().orElse(null);
    }

    /**
     * The steward the user acts for on the sheet's today: who delegated the steward role to them,
     * while they are not a steward themselves; null otherwise.
     */
    @Transactional(readOnly = true)
    public String actingFor(String sheetId, String user) {
        if (user == null || givenRoleOf(sheetId, user) == Role.steward) {
            return null;
        }
        Delegation d = delegation(sheetId, user);
        return d == null ? null : d.getDelegatedBy();
    }

    /**
     * Delegate the steward role to {@code name} from {@code from} to {@code to} (inclusive; a blank
     * date is the sheet's today). Refused unless {@code user} is given the steward role, or when the
     * to-date is before the from-date.
     */
    @Transactional
    public Delegation delegate(String sheetId, String name, LocalDate from, LocalDate to, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        String by = user.strip();
        if (givenRoleOf(sheetId, by) != Role.steward) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can delegate the steward role");
        }
        LocalDate f = from != null ? from : sheet.getToday();
        LocalDate t = to != null ? to : sheet.getToday();
        if (t.isBefore(f)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The to-date is before the from-date");
        }
        Delegation saved = delegations.saveAndFlush(new Delegation(sheetId, name.strip(), by, f, t));
        events.publishEvent(new AuditEvent("DELEGATED", sheetId, by,
                "user=" + saved.getUserName(), "from=" + f, "to=" + t));
        return saved;
    }

    /** Give a user name a role on the sheet; refused for an unknown role. */
    @Transactional
    public SheetRole setRole(String sheetId, String name, String roleName, String user) {
        Role role = Role.parse(roleName == null ? null : roleName.strip());
        if (role == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such role");
        }
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        String who = name.strip();
        SheetRole r = roles.findById(new SheetRole.Key(sheetId, who)).orElseGet(() -> new SheetRole(sheetId, who, role));
        r.setRole(role);
        SheetRole saved = roles.saveAndFlush(r);
        events.publishEvent(new AuditEvent("ROLE_SET", sheetId, user.strip(),
                "user=" + saved.getUserName(), "role=" + saved.getRole().name()));
        return saved;
    }

    /** The sheet's clerk limit in force on its today, or null for none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return sheets.get(sheetId).getClerkLimit();
    }

    /** A sheet with its settings, its parent sheet's id (null: none) and its policy versions in the order made. */
    public record SheetSettings(Sheet sheet, String parent, List<PolicyVersion> policyVersions) {
    }

    /** The sheet with its settings. */
    @Transactional(readOnly = true)
    public SheetSettings settings(String sheetId) {
        return new SheetSettings(sheets.get(sheetId), parents.parentOf(sheetId),
                policyVersions.findBySheetIdOrderByNumberAsc(sheetId));
    }

    /** A policy version as listed: its number, from-date (null: in force always), key, value, and how many of the sheet's claims it is the policy version of. */
    public record PolicyVersionLine(int number, LocalDate from, String key, String value, long claims) {
    }

    /**
     * The sheet's policy versions in the order made, each with how many of the sheet's claims have it
     * as their policy version: the claim's policy version is the number of versions in force on its
     * date.
     */
    @Transactional(readOnly = true)
    public List<PolicyVersionLine> policyVersionLines(String sheetId) {
        List<PolicyVersion> versions = policyVersions.findBySheetIdOrderByNumberAsc(sheetId);
        long[] counts = new long[versions.size() + 1];
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            int on = (int) versions.stream().filter(v -> v.inForceOn(c.getDate())).count();
            counts[on]++;
        }
        return versions.stream().map(v -> new PolicyVersionLine(v.getNumber(), v.getFromDate(), v.getKey(),
                v.getValue(), v.getNumber() < counts.length ? counts[v.getNumber()] : 0)).toList();
    }

    /**
     * Refuse (422) a parent the sheet may not name: itself, a sheet that has never been loaded, or a
     * sheet that has this sheet as an ancestor. Null (none) is always allowed.
     */
    private void checkParent(String sheetId, String parent) {
        if (parent == null) {
            return;
        }
        if (parent.equals(sheetId)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "A sheet cannot be its own parent");
        }
        if (sheetRows.findById(parent).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "No such sheet: " + parent);
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String at = parent; at != null && seen.add(at); at = parents.parentOf(at)) {
            if (at.equals(sheetId)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "The parent sheet has this sheet as an ancestor");
            }
        }
    }

    /**
     * One dated setting the form sent: its key, its value (null: none — no clerk limit, no cap, a
     * grade on the sheet's terms) and its from-date (null: the sheet's today, and the audit line
     * names no from-date). {@code text} is the value as the audit line shows it.
     */
    public record DatedSetting(String key, BigDecimal value, String text, LocalDate from) {
    }

    /** One permission-matrix entry the form sent: the action and its roles, normalised ("" for the standing rule). */
    public record Permission(String action, String roles) {
    }

    /** The roles that may take each action when the matrix leaves it blank. */
    private static final java.util.Map<String, java.util.Set<Role>> STANDING = java.util.Map.of(
            "open", java.util.Set.of(Role.clerk, Role.restricted, Role.steward),
            "settle", java.util.Set.of(Role.clerk, Role.restricted, Role.steward),
            "void", java.util.Set.of(Role.clerk, Role.restricted, Role.steward),
            "close", java.util.Set.of(Role.clerk, Role.restricted, Role.steward),
            "reassign", java.util.Set.of(Role.steward),
            "reopen", java.util.Set.of(Role.steward),
            "today", java.util.Set.of(Role.clerk, Role.restricted, Role.steward));

    /**
     * A permission entry as typed, normalised: its roles trimmed and joined by commas, without repeats;
     * "" when blank. Null when it names a role that does not exist (or an empty one).
     */
    public static String normaliseRoles(String typed) {
        if (typed == null || typed.isBlank()) {
            return "";
        }
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String part : typed.split(",", -1)) {
            Role r = Role.parse(part.strip());
            if (r == null) {
                return null;
            }
            out.add(r.name());
        }
        return String.join(",", out);
    }

    /** The roles that may take the action on the sheet: those the matrix sets, else the standing rule. */
    public static java.util.Set<Role> allowed(Sheet sheet, String action) {
        String set = sheet.getPermission(action);
        if (set == null || set.isBlank()) {
            return STANDING.get(action);
        }
        java.util.Set<Role> out = java.util.EnumSet.noneOf(Role.class);
        for (String part : set.split(",")) {
            Role r = Role.parse(part.strip());
            if (r != null) {
                out.add(r);
            }
        }
        return out;
    }

    /** Whether the user's role may take the action on the sheet. */
    @Transactional(readOnly = true)
    public boolean may(String sheetId, String user, String action) {
        return allowed(sheets.get(sheetId), action).contains(roleOf(sheetId, user));
    }

    /** Whether the user is a viewer on the sheet, who may change nothing. */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheetId, String user) {
        return user != null && roleOf(sheetId, user) == Role.viewer;
    }

    /** Whether the sheet is archived, so every change to it is refused. */
    @Transactional(readOnly = true)
    public boolean isArchived(String sheetId) {
        return sheetId != null && sheets.isArchived(sheetId);
    }

    /** Refuse (403) any change to an archived sheet, and any change asked for by a viewer on the sheet. */
    @Transactional(readOnly = true)
    public void requireEditor(String sheetId, String user) {
        if (isArchived(sheetId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The sheet is archived: nothing on it may change");
        }
        if (isViewer(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "A viewer may change nothing here");
        }
    }

    /** Refuse (403), unless the user's role may take the action on the sheet. */
    @Transactional(readOnly = true)
    public void require(String sheetId, String user, String action) {
        if (!may(sheetId, user, action)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your role may not " + action + " here");
        }
    }

    /**
     * Save the settings the form sent: each dated setting in {@code dated}, in the order given, is
     * recorded from its from-date (a value already recorded from that date is replaced; the values
     * recorded from other dates are kept), then the policy date when {@code setPolicyDate} (null
     * clears it), then the period-numbering-from date when {@code setPeriodNumberingFrom} (null clears
     * it), then the entry date when {@code setEntryDate} (null: off), then the grace days when {@code setGraceDays} (null: off), then the escalation gap when {@code setEscalateAfter} (null: off), then the review SLA when {@code setReviewSla} (null: none), then the pending SLA when {@code setPendingSla} (null: none), then the maximum of open claims per person when {@code setMaxOpen} (null: none), then the score log when {@code setScoreLog} (false: off), then the mid score threshold when {@code setScoreMid} (null: blank), then the high score threshold when {@code setScoreHigh} (null: blank), then the proof kinds when {@code setProofKinds} (null: none), then the default grade when {@code setDefaultGrade} (null: A), then the pot when {@code setPot} (null: none), then the fiscal year start month when not null, then the alert threshold when {@code setAlertThreshold} (null: off), then the parent sheet when {@code setParent} (null: none; refused, before anything is saved, when it is the sheet itself, a sheet never loaded, or one that has this sheet as an ancestor). Each change is followed by the rollup lines of the figures it moved.
     */
    @Transactional
    public SheetSettings saveSettings(String sheetId, List<DatedSetting> dated, boolean setPolicyDate, LocalDate policyDate,
            boolean setPeriodNumberingFrom, LocalDate periodNumberingFrom, boolean setEntryDate, LocalDate entryDate,
            boolean setGraceDays, Integer graceDays, boolean setEscalateAfter, Integer escalateAfter,
            boolean setReviewSla, Integer reviewSla, boolean setPendingSla, Integer pendingSla, boolean setMaxOpen, Integer maxOpen, boolean setScoreLog, boolean scoreLog, boolean setScoreMid, Integer scoreMid, boolean setScoreHigh, Integer scoreHigh,
            boolean setProofKinds, String proofKinds, boolean setDefaultGrade, String defaultGrade, boolean setPot, BigDecimal pot, Integer fiscalStartMonth,
            boolean setAlertThreshold, BigDecimal alertThreshold,
            List<Permission> permissions, boolean setParent, String parent, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (setParent) {
            checkParent(sheetId, parent);
        }
        for (DatedSetting d : dated) {
            LocalDate from = d.from() != null ? d.from() : sheet.getToday();
            rollup.tracking(sheetId, user, () -> {
                sheet.recordSetting(d.key(), from, d.value());
                if (Sheet.POLICY_KEYS.contains(d.key())) {
                    // Every change to a policy setting is a new policy version, numbered in the order made.
                    int number = (int) policyVersions.countBySheetId(sheetId) + 1;
                    policyVersions.save(new PolicyVersion(sheetId, number, d.key(), from, d.text()));
                }
                entityManager.flush();
                if (d.from() == null) {
                    events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                            "key=" + d.key(), "value=" + d.text()));
                } else {
                    events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                            "key=" + d.key(), "value=" + d.text(), "from=" + d.from()));
                }
                return sheet;
            });
        }
        if (setPolicyDate) {
            // The policy date decides how live figures round (null: the sheet's today).
            rollup.tracking(sheetId, user, () -> {
                sheet.setPolicyDate(policyDate);
                entityManager.flush();
                events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                        "key=policy-date", "value=" + (policyDate == null ? "" : policyDate.toString())));
                return sheet;
            });
        }
        if (setPeriodNumberingFrom) {
            // Decides only how claims settled from now on are numbered: no figure moves.
            sheet.setPeriodNumberingFrom(periodNumberingFrom);
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=period-numbering-from", "value=" + (periodNumberingFrom == null ? "" : periodNumberingFrom.toString())));
        }
        if (setEntryDate) {
            // Decides only the default date of claims added from now on: no figure moves.
            sheet.setEntryDate(entryDate);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=entry-date", "value=" + (entryDate == null ? "" : entryDate.toString())));
        }
        if (setGraceDays) {
            // Decides only which periods close when the sheet's today next changes: no figure moves.
            sheet.setGraceDays(graceDays);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=grace-days", "value=" + (graceDays == null ? "" : graceDays.toString())));
        }
        if (setEscalateAfter) {
            // Decides only which later reminders escalate: no figure moves.
            sheet.setEscalateAfter(escalateAfter);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=escalate-after", "value=" + (escalateAfter == null ? "" : escalateAfter.toString())));
        }
        if (setReviewSla) {
            // Decides only which REVIEW claims show as late, worked out as they are shown: no figure moves.
            sheet.setReviewSla(reviewSla);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=review-sla", "value=" + (reviewSla == null ? "" : reviewSla.toString())));
        }
        if (setPendingSla) {
            // Decides only which PENDING claims show as late, worked out as they are shown: no figure moves.
            sheet.setPendingSla(pendingSla);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=pending-sla", "value=" + (pendingSla == null ? "" : pendingSla.toString())));
        }
        if (setMaxOpen) {
            // Decides only which later openings are refused: no figure moves.
            sheet.setMaxOpen(maxOpen);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=max-open", "value=" + (maxOpen == null ? "" : maxOpen.toString())));
        }
        if (setScoreLog) {
            // Decides only which SCORE lines a later change of the sheet's today writes: no figure moves.
            sheet.setScoreLog(scoreLog);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=score-log", "value=" + (scoreLog ? "on" : "")));
        }
        if (setScoreMid) {
            // Decides only the people's bands, worked out as they are shown: no figure moves.
            sheet.setScoreMid(scoreMid);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=score-mid", "value=" + (scoreMid == null ? "" : scoreMid.toString())));
        }
        if (setScoreHigh) {
            // Decides only the people's bands, worked out as they are shown: no figure moves.
            sheet.setScoreHigh(scoreHigh);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=score-high", "value=" + (scoreHigh == null ? "" : scoreHigh.toString())));
        }
        if (setProofKinds) {
            // Decides only which proofs a claim needs before it is settled or approved: no figure moves.
            sheet.setProofKinds(proofKinds);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=proof-kinds", "value=" + (proofKinds == null ? "" : proofKinds)));
        }
        if (setDefaultGrade) {
            // Decides only the grade of people added from now on without one: no one changes.
            sheet.setDefaultGrade(defaultGrade);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=default-grade", "value=" + (defaultGrade == null ? "" : defaultGrade)));
        }
        if (setPot) {
            // Decides the pools' cuts, worked out as they are shown; the cap covers a person's cut total, so
            // their due-total may move.
            rollup.tracking(sheetId, user, () -> {
                sheet.setPot(pot);
                entityManager.flush();
                events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                        "key=pot", "value=" + (pot == null ? "" : pot.toPlainString())));
                return sheet;
            });
        }
        if (fiscalStartMonth != null) {
            // Decides only which fiscal year a period is shown in: no figure moves.
            sheet.setFiscalStartMonth(fiscalStartMonth);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=fiscal-start-month", "value=" + fiscalStartMonth));
        }
        if (setAlertThreshold) {
            // Decides only which later changes write an ALERT: no figure moves.
            sheet.setAlertThreshold(alertThreshold);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=alert-threshold", "value=" + (alertThreshold == null ? "" : alertThreshold.toPlainString())));
        }
        for (Permission p : permissions) {
            // Decides only who may take an action from now on: no figure moves.
            sheet.setPermission(p.action(), p.roles());
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=perm-" + p.action(), "value=" + p.roles()));
        }
        if (setParent) {
            // The rates a grade falls back on change: the figures may move.
            rollup.tracking(sheetId, user, () -> {
                if (parent == null) {
                    parents.findById(sheetId).ifPresent(parents::delete);
                } else {
                    SheetParent link = parents.findById(sheetId).orElseGet(() -> new SheetParent(sheetId, parent));
                    link.setParentSheet(parent);
                    parents.save(link);
                }
                parents.flush();
                events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                        "key=parent", "value=" + (parent == null ? "" : parent)));
                return sheet;
            });
        }
        return new SheetSettings(sheet, parents.parentOf(sheetId), policyVersions.findBySheetIdOrderByNumberAsc(sheetId));
    }

    /**
     * Whether the user may settle outright a claim of this due: a due of n/a (null) is within any
     * limit, and a steward settles anything; a clerk's settle of a claim above the clerk limit in
     * force on the claim's own date for its person's grade (the grade's own when set, else the sheet's) instead sends it for a steward's approval. Runs in the caller's transaction.
     */
    @Transactional(readOnly = true)
    public boolean maySettle(String sheetId, String user, String grade, LocalDate claimDate, BigDecimal due) {
        BigDecimal limit = sheets.get(sheetId).clerkLimitFor(grade, claimDate);
        if (due == null || limit == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return roleOf(sheetId, user) == Role.steward;
    }

    /** Whether the user is a steward on the sheet. */
    @Transactional(readOnly = true)
    public boolean isSteward(String sheetId, String user) {
        return roleOf(sheetId, user) == Role.steward;
    }

    /** Refuse, unless the user is a steward on the sheet (who approves or rejects a PENDING claim). */
    @Transactional(readOnly = true)
    public void requireSteward(String sheetId, String user) {
        requireSteward(sheetId, user, "Only a steward can approve or reject a claim");
    }

    /** Refuse (403) with the reason given, unless the user is a steward on the sheet. */
    @Transactional(readOnly = true)
    public void requireSteward(String sheetId, String user, String reason) {
        if (roleOf(sheetId, user) != Role.steward) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, reason);
        }
    }
}
