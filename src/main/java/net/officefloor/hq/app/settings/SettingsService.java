package net.officefloor.hq.app.settings;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.delegation.DelegationService;
import net.officefloor.hq.app.sheet.DatedSetting;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** A sheet's settings: the role each user name holds, the clerk limit, the floor, the terms, the late percent, the policy date and the cap. */
@Service
public class SettingsService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final Audit audit;
    private final DelegationService delegations;
    private final SheetRepository sheetStore;

    public SettingsService(SheetRoleRepository roles, SheetService sheets, Audit audit, DelegationService delegations,
            SheetRepository sheetStore) {
        this.sheetStore = sheetStore;
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
        this.delegations = delegations;
    }

    /** The roles set on the sheet, by user name. */
    @Transactional
    public List<SheetRole> roles(String sheetId, String user) {
        sheets.load(sheetId, user);
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /** Assign a role to a user name. */
    @Transactional
    public SheetRole setRole(String sheetId, String user, String name, Role role) {
        sheets.load(sheetId, user);
        SheetRole held = roles.findBySheetIdAndUserName(sheetId, name).orElse(null);
        if (held == null) {
            held = new SheetRole(sheetId, name, role);
        } else {
            held.setRole(role);
        }
        SheetRole saved = roles.saveAndFlush(held);
        audit.change("ROLE_SET", sheetId, user, "user=" + name, "role=" + role.value());
        return saved;
    }

    /**
     * The role a user name acts in on the sheet: clerk unless set otherwise, and steward while a
     * delegation of the steward role to them covers the sheet's today.
     */
    @Transactional
    public Role roleOf(String sheetId, String name) {
        Role held = roles.findBySheetIdAndUserName(sheetId, name).map(SheetRole::getRole).orElse(Role.CLERK);
        if (held != Role.STEWARD && delegations.actingFor(sheetId, name).isPresent()) {
            return Role.STEWARD;
        }
        return held;
    }

    /** Whether a user name is a viewer on the sheet: one who sees everything and can change nothing. */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheetId, String name) {
        return roleOf(sheetId, name) == Role.VIEWER;
    }

    /** The actions the permission matrix covers, each with the roles that may take it under the standing rule. */
    public static final Map<String, List<Role>> PERMISSIONS = permissions();

    private static Map<String, List<Role>> permissions() {
        Map<String, List<Role>> m = new LinkedHashMap<>();
        List<Role> both = List.of(Role.CLERK, Role.STEWARD);
        m.put("open", both);
        m.put("settle", both);
        m.put("void", both);
        m.put("reassign", List.of(Role.STEWARD));
        m.put("close", both);
        m.put("reopen", List.of(Role.STEWARD));
        // anyone but a viewer may change the sheet's today
        m.put("today", both);
        return java.util.Collections.unmodifiableMap(m);
    }

    /** The setting key of an action's permission entry. */
    public static String permissionKey(String action) {
        return "perm-" + action;
    }

    /**
     * The roles an action's permission entry names, in the order given, each trimmed; empty for a
     * blank entry (the standing rule). Refused (400) when any entry is not a role.
     */
    public static List<Role> parseRoles(String value) {
        List<Role> out = new ArrayList<>();
        if (value == null || value.isBlank()) {
            return out;
        }
        for (String part : value.split(",", -1)) {
            Role r = Role.parse(part.trim()).filter(x -> x != Role.VIEWER && x != Role.RESTRICTED).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A permission is a comma separated list of roles: clerk, steward"));
            if (!out.contains(r)) {
                out.add(r);
            }
        }
        return out;
    }

    /** Whether a user name's role may take an action on the sheet: by the sheet's permission entry, or the standing rule when it is blank. */
    @Transactional
    public boolean allowed(String sheetId, String user, String action) {
        Sheet sheet = sheets.load(sheetId, user);
        List<Role> roles = sheet.inForce(permissionKey(action), null).map(DatedSetting::getValue)
                .map(SettingsService::parseRoles).filter(r -> !r.isEmpty()).orElse(PERMISSIONS.get(action));
        Role role = roleOf(sheetId, user);
        // a restricted user takes actions as a clerk does: only what they see is restricted
        return roles.contains(role == Role.RESTRICTED ? Role.CLERK : role);
    }

    /** Refuse (403) an action the user name's role is not allowed on the sheet. */
    @Transactional
    public void requireAllowed(String sheetId, String user, String action, String refusal) {
        if (!allowed(sheetId, user, action)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, refusal);
        }
    }

    /**
     * Save permission entries, by action, in the order of {@link #PERMISSIONS}: each the roles that
     * may take it (blank: the standing rule). Not dated.
     */
    @Transactional
    public Sheet savePermissions(String sheetId, String user, Map<String, String> entries) {
        Sheet saved = sheets.load(sheetId, user);
        for (String action : PERMISSIONS.keySet()) {
            if (!entries.containsKey(action)) {
                continue;
            }
            List<Role> roles = parseRoles(entries.get(action));
            String value = roles.isEmpty() ? null
                    : String.join(",", roles.stream().map(Role::value).toList());
            String key = permissionKey(action);
            saved = sheets.record(sheetId, user, key, null, value, false, () -> audit.change("SETTING_CHANGED",
                    sheetId, user, "key=" + key, "value=" + (value == null ? "" : value)));
        }
        return saved;
    }

    /** The sheet, with all its settings. */
    @Transactional
    public Sheet sheet(String sheetId, String user) {
        return sheets.load(sheetId, user);
    }

    /** The sheet's clerk limit; null for no limit. */
    @Transactional
    public BigDecimal clerkLimit(String sheetId, String user) {
        return sheets.load(sheetId, user).getClerkLimit();
    }

    /**
     * Save the settings the form changed, in one go: the clerk limit when {@code setLimit} (null: no
     * limit), then the floor when it is given, then the terms when they are given, then each grade's
     * own terms given (A, B, C), then the late percent when it is given, then the policy date when
     * {@code setPolicyDate} (null: blank, the sheet's today), then the period numbering from-date when
     * {@code setPeriodNumberingFrom} (null: off), then the cap when {@code setCap} (null: none), then the proof threshold when
     * {@code setProofThreshold} (null: none), then the grace days when {@code setGraceDays}, then the note
     * threshold when {@code setNoteThreshold} (null: none), then the entry date when {@code setEntryDate}
     * (null: off), then each grade's grace days given in {@code gradeGrace} (A, B, C; null: none), then each
     * grade's proof threshold given in {@code gradeProofThreshold} (A, B, C; null: none), then the pot
     * when {@code setPot} (null: none; not dated), then the parent sheet when {@code setParent} (null: none;
     * not dated — a parent refused is refused before anything is saved), then the fiscal year start
     * month when {@code setFiscalStartMonth} (1 to 12; not dated — refused before anything is saved), then the
     * alert threshold when {@code setAlertThreshold} (null: off; not dated), then the rounding mode when
     * {@code setRounding} (half-up or half-even; blank: none; anything else refused before anything is saved), then the
     * review threshold when {@code setReviewThreshold} (null: none), then the escalation gap when
     * {@code setEscalateAfter} (null: off; not dated), then the review SLA when {@code setReviewSla}
     * (null: none; not dated), then the proof kinds when {@code setProofKinds} (blank: none; not dated —
     * a kind other than receipt or photo is refused before anything is saved), then the default grade when
     * {@code setDefaultGrade} (A, B or C; blank: A; not dated — anything else refused before anything is saved), then
     * the mid and high score thresholds when {@code setScoreMid} / {@code setScoreHigh} (whole numbers; null: blank; not dated),
     * then the score log switch when {@code setScoreLog} (on, or blank for off; not dated — anything else refused before
     * anything is saved). Each
     * dated setting (all but the policy date and the period numbering date) is recorded from its
     * from-date in {@code from}, by key, or from the sheet's today when none is given.
     */
    @Transactional
    public Sheet save(String sheetId, String user, boolean setLimit, BigDecimal limit, BigDecimal floor,
            Integer terms, Map<String, Integer> gradeTerms, BigDecimal latePct, boolean setPolicyDate, LocalDate policyDate,
            boolean setPeriodNumberingFrom, LocalDate periodNumberingFrom, boolean setCap, BigDecimal cap,
            boolean setProofThreshold, BigDecimal proofThreshold, Map<String, LocalDate> from,
            boolean setGraceDays, Integer graceDays, boolean setNoteThreshold, BigDecimal noteThreshold,
            boolean setEntryDate, LocalDate entryDate, Map<String, Integer> gradeGrace,
            Map<String, BigDecimal> gradeProofThreshold, boolean setPot, BigDecimal pot, boolean setParent,
            String parent, boolean setFiscalStartMonth, Integer fiscalStartMonth, boolean setAlertThreshold,
            BigDecimal alertThreshold, boolean setRounding, String rounding, boolean setReviewThreshold,
            BigDecimal reviewThreshold, boolean setEscalateAfter, Integer escalateAfter, boolean setReviewSla,
            Integer reviewSla, boolean setProofKinds, String proofKinds, boolean setDefaultGrade, String defaultGrade,
            Map<String, BigDecimal> gradeClerkLimit, boolean setScoreMid, Integer scoreMid,
            boolean setScoreHigh, Integer scoreHigh, boolean setScoreLog, String scoreLog) {
        Sheet saved = sheets.load(sheetId, user);
        String roundingValue = setRounding ? roundingValue(rounding) : null;
        String proofKindsValue = setProofKinds ? proofKindsValue(proofKinds) : null;
        String defaultGradeValue = setDefaultGrade ? defaultGradeValue(defaultGrade) : null;
        String scoreLogValue = setScoreLog ? scoreLogValue(scoreLog) : null;
        if (setParent) {
            checkParent(sheetId, parent);
        }
        if (setFiscalStartMonth) {
            checkFiscalStartMonth(fiscalStartMonth);
        }
        Map<String, LocalDate> froms = from == null ? Map.of() : from;
        if (setLimit) {
            saved = record(sheetId, user, Sheet.CLERK_LIMIT, froms.get(Sheet.CLERK_LIMIT), amount(limit), false);
        }
        if (gradeClerkLimit != null) {
            for (String grade : GRADES) {
                if (gradeClerkLimit.containsKey(grade)) {
                    // no figure moves: the limit only decides whether a clerk's settle goes PENDING
                    String key = Sheet.gradeClerkLimitKey(grade);
                    saved = record(sheetId, user, key, froms.get(key), amount(gradeClerkLimit.get(grade)), false);
                }
            }
        }
        if (floor != null) {
            saved = record(sheetId, user, Sheet.FLOOR, froms.get(Sheet.FLOOR), amount(floor), true);
        }
        if (terms != null) {
            saved = record(sheetId, user, Sheet.TERMS, froms.get(Sheet.TERMS), String.valueOf(terms), true);
        }
        if (gradeTerms != null) {
            for (String grade : GRADES) {
                Integer t = gradeTerms.get(grade);
                if (t != null) {
                    // claims already made keep their due-by: nothing moves
                    String key = Sheet.gradeTermsKey(grade);
                    saved = record(sheetId, user, key, froms.get(key), String.valueOf(t), false);
                }
            }
        }
        if (latePct != null) {
            saved = record(sheetId, user, Sheet.LATE_PCT, froms.get(Sheet.LATE_PCT), amount(latePct), true);
        }
        if (setPolicyDate) {
            saved = setPolicyDate(sheetId, user, policyDate);
        }
        if (setPeriodNumberingFrom) {
            saved = setPeriodNumberingFrom(sheetId, user, periodNumberingFrom);
        }
        if (setCap) {
            saved = record(sheetId, user, Sheet.CAP, froms.get(Sheet.CAP), amount(cap), true);
        }
        if (setProofThreshold) {
            // no figure moves: the threshold only decides whether a claim may be settled without a proof
            saved = record(sheetId, user, Sheet.PROOF_THRESHOLD, froms.get(Sheet.PROOF_THRESHOLD),
                    amount(proofThreshold), false);
        }
        if (setGraceDays) {
            saved = setGraceDays(sheetId, user, graceDays);
        }
        if (setNoteThreshold) {
            // no figure moves: the threshold only decides whether a claim may be opened with an empty note
            saved = record(sheetId, user, Sheet.NOTE_THRESHOLD, froms.get(Sheet.NOTE_THRESHOLD),
                    amount(noteThreshold), false);
        }
        if (setEntryDate) {
            saved = setEntryDate(sheetId, user, entryDate);
        }
        if (gradeGrace != null) {
            for (String grade : GRADES) {
                if (gradeGrace.containsKey(grade)) {
                    // a grade's grace moves when its claims are overdue and how their late charge is counted
                    Integer g = gradeGrace.get(grade);
                    String key = Sheet.graceKey(grade);
                    saved = record(sheetId, user, key, froms.get(key), g == null ? null : String.valueOf(g), true);
                }
            }
        }
        if (gradeProofThreshold != null) {
            for (String grade : GRADES) {
                if (gradeProofThreshold.containsKey(grade)) {
                    // no figure moves: the threshold only decides whether a claim may be settled without a proof
                    String key = Sheet.gradeProofThresholdKey(grade);
                    saved = record(sheetId, user, key, froms.get(key), amount(gradeProofThreshold.get(grade)), false);
                }
            }
        }
        if (setPot) {
            saved = setPot(sheetId, user, pot);
        }
        if (setParent) {
            saved = setParent(sheetId, user, parent);
        }
        if (setFiscalStartMonth) {
            saved = setFiscalStartMonth(sheetId, user, fiscalStartMonth);
        }
        if (setAlertThreshold) {
            saved = setAlertThreshold(sheetId, user, alertThreshold);
        }
        if (setRounding) {
            // every live figure of a claim dated on or after the from-date rounds by the mode
            saved = record(sheetId, user, Sheet.ROUNDING, froms.get(Sheet.ROUNDING), roundingValue, true);
        }
        if (setReviewThreshold) {
            // no figure moves: the threshold only decides whether a claim opened goes to review first
            saved = record(sheetId, user, Sheet.REVIEW_THRESHOLD, froms.get(Sheet.REVIEW_THRESHOLD),
                    amount(reviewThreshold), false);
        }
        if (setEscalateAfter) {
            saved = setEscalateAfter(sheetId, user, escalateAfter);
        }
        if (setReviewSla) {
            saved = setReviewSla(sheetId, user, reviewSla);
        }
        if (setProofKinds) {
            saved = setProofKinds(sheetId, user, proofKindsValue);
        }
        if (setDefaultGrade) {
            saved = setDefaultGrade(sheetId, user, defaultGradeValue);
        }
        if (setScoreMid) {
            saved = setScoreThreshold(sheetId, user, Sheet.SCORE_MID, scoreMid);
        }
        if (setScoreHigh) {
            saved = setScoreThreshold(sheetId, user, Sheet.SCORE_HIGH, scoreHigh);
        }
        if (setScoreLog) {
            saved = setScoreLog(sheetId, user, scoreLogValue);
        }
        return saved;
    }

    /**
     * Proof kinds as they are recorded: the kinds listed (receipt, photo), trimmed, comma separated, each
     * once in the order first listed; null (none) for blank. Any other kind is refused (400) before
     * anything is saved.
     */
    private static String proofKindsValue(String kinds) {
        if (kinds == null || kinds.isBlank()) {
            return null;
        }
        LinkedHashSet<String> listed = new LinkedHashSet<>();
        for (String k : kinds.split(",")) {
            String kind = k.trim();
            if (kind.isEmpty()) {
                continue;
            }
            if (!kind.equals(Claim.RECEIPT) && !kind.equals(Claim.PHOTO)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A proof kind is receipt or photo.");
            }
            listed.add(kind);
        }
        return listed.isEmpty() ? null : String.join(",", listed);
    }

    /** A default grade as it is recorded: A, B or C; null (none: A) for blank. Anything else is refused (400). */
    private static String defaultGradeValue(String grade) {
        if (grade == null || grade.isBlank()) {
            return null;
        }
        String g = grade.trim();
        if (!GRADES.contains(g)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The default grade is A, B or C.");
        }
        return g;
    }

    /** Change the sheet's default grade (null: A). Not dated; no one's grade changes. */
    @Transactional
    public Sheet setDefaultGrade(String sheetId, String user, String grade) {
        return sheets.record(sheetId, user, Sheet.DEFAULT_GRADE, null, grade, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.DEFAULT_GRADE, "value=" + (grade == null ? "" : grade)));
    }

    /** Change the sheet's proof kinds (null: none). Not dated; no figure in the audit moves. */
    @Transactional
    public Sheet setProofKinds(String sheetId, String user, String kinds) {
        return sheets.record(sheetId, user, Sheet.PROOF_KINDS, null, kinds, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.PROOF_KINDS, "value=" + (kinds == null ? "" : kinds)));
    }

    /**
     * A rounding mode as it is recorded: half-up or half-even; null (none) for blank. Anything else is
     * refused (400) before anything is saved.
     */
    private static String roundingValue(String rounding) {
        if (rounding == null || rounding.isBlank()) {
            return null;
        }
        String v = rounding.trim();
        if (!v.equals(Sheet.HALF_UP) && !v.equals(Sheet.HALF_EVEN)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A rounding mode is half-up or half-even.");
        }
        return v;
    }

    /** Refuse (400) a fiscal year start month that is not a month, 1 to 12. */
    private static void checkFiscalStartMonth(Integer month) {
        if (month == null || month < 1 || month > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A fiscal year start month is 1 to 12.");
        }
    }

    /** Change the month (1 to 12) the sheet's fiscal year starts in. Not dated; no figure in the audit moves. */
    @Transactional
    public Sheet setFiscalStartMonth(String sheetId, String user, Integer month) {
        checkFiscalStartMonth(month);
        String value = String.valueOf(month);
        return sheets.record(sheetId, user, Sheet.FISCAL_START_MONTH, null, value, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.FISCAL_START_MONTH, "value=" + value));
    }

    /**
     * Refuse (400) a parent sheet (null or blank: none) that is the sheet itself, that has never been
     * loaded, or that has the sheet as an ancestor.
     */
    private void checkParent(String sheetId, String parent) {
        if (parent == null || parent.isBlank()) {
            return;
        }
        if (parent.equals(sheetId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A sheet cannot be its own parent.");
        }
        if (!sheetStore.existsById(parent)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The parent sheet does not exist: " + parent);
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        String at = parent;
        while (at != null && seen.add(at)) {
            if (at.equals(sheetId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "The parent sheet has this sheet as an ancestor: " + parent);
            }
            at = sheetStore.findById(at).map(Sheet::getParent).orElse(null);
        }
    }

    /**
     * Change the sheet's parent (null or blank: none), checked as {@link #checkParent} says. Not dated;
     * ROLLUP/TOTALS lines follow for the figures it moves.
     */
    @Transactional
    public Sheet setParent(String sheetId, String user, String parent) {
        checkParent(sheetId, parent);
        String value = parent == null || parent.isBlank() ? null : parent.trim();
        return sheets.record(sheetId, user, Sheet.PARENT, null, value, true, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.PARENT, "value=" + (value == null ? "" : value)));
    }

    /** Change the sheet's alert threshold (null: off). Not dated; no figure in the audit moves. */
    @Transactional
    public Sheet setAlertThreshold(String sheetId, String user, BigDecimal threshold) {
        String value = amount(threshold);
        return sheets.record(sheetId, user, Sheet.ALERT_THRESHOLD, null, value, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.ALERT_THRESHOLD, "value=" + (value == null ? "" : value)));
    }

    /**
     * Change the sheet's pot (null: none). Not dated; the cuts it moves can move due-totals (the cap
     * covers a person's due-total plus their cut total), so the figures are audited.
     */
    @Transactional
    public Sheet setPot(String sheetId, String user, BigDecimal pot) {
        String value = amount(pot);
        return sheets.record(sheetId, user, Sheet.POT, null, value, true, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.POT, "value=" + (value == null ? "" : value)));
    }

    /** The keys of the dated settings. */
    public static final List<String> DATED_KEYS = List.of(Sheet.CLERK_LIMIT, Sheet.FLOOR, Sheet.TERMS,
            Sheet.gradeTermsKey("A"), Sheet.gradeTermsKey("B"), Sheet.gradeTermsKey("C"), Sheet.LATE_PCT, Sheet.CAP,
            Sheet.PROOF_THRESHOLD, Sheet.NOTE_THRESHOLD, Sheet.graceKey("A"), Sheet.graceKey("B"), Sheet.graceKey("C"),
            Sheet.gradeProofThresholdKey("A"), Sheet.gradeProofThresholdKey("B"), Sheet.gradeProofThresholdKey("C"),
            Sheet.ROUNDING, Sheet.REVIEW_THRESHOLD,
            Sheet.gradeClerkLimitKey("A"), Sheet.gradeClerkLimitKey("B"), Sheet.gradeClerkLimitKey("C"));

    /** An amount as it is recorded: two decimals; null (none) stays null. */
    private static String amount(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    /**
     * Record a dated setting's value from a date (null: the sheet's today), replacing a value
     * recorded from that date. SETTING_CHANGED carries from=&lt;date&gt; at its end when a from-date
     * was given; ROLLUP/TOTALS lines follow for the figures it moves when {@code moves}.
     */
    private Sheet record(String sheetId, String user, String key, LocalDate from, String value, boolean moves) {
        LocalDate on = from == null ? sheets.today(sheetId, user) : from;
        return sheets.record(sheetId, user, key, on, value, moves, () -> {
            String v = "value=" + (value == null ? "" : value);
            if (from == null) {
                audit.change("SETTING_CHANGED", sheetId, user, "key=" + key, v);
            } else {
                audit.change("SETTING_CHANGED", sheetId, user, "key=" + key, v, "from=" + from);
            }
        });
    }

    /** Change the sheet's grace days (null: off). Not dated: nothing moves until the today changes. */
    @Transactional
    public Sheet setGraceDays(String sheetId, String user, Integer graceDays) {
        String value = graceDays == null ? null : String.valueOf(graceDays);
        return sheets.record(sheetId, user, Sheet.GRACE_DAYS, null, value, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.GRACE_DAYS, "value=" + (value == null ? "" : value)));
    }

    /** Change the sheet's pending SLA in days (null: none). Not dated; no figure moves. */
    @Transactional
    public Sheet setPendingSla(String sheetId, String user, Integer pendingSla) {
        String value = pendingSla == null ? null : String.valueOf(pendingSla);
        return sheets.record(sheetId, user, Sheet.PENDING_SLA, null, value, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.PENDING_SLA, "value=" + (value == null ? "" : value)));
    }

    /** Change the sheet's review SLA in days (null: none). Not dated; no figure moves. */
    @Transactional
    public Sheet setReviewSla(String sheetId, String user, Integer reviewSla) {
        String value = reviewSla == null ? null : String.valueOf(reviewSla);
        return sheets.record(sheetId, user, Sheet.REVIEW_SLA, null, value, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.REVIEW_SLA, "value=" + (value == null ? "" : value)));
    }

    /** Change the sheet's maximum of open claims per person (null: none). Not dated; no figure moves. */
    @Transactional
    public Sheet setMaxOpen(String sheetId, String user, Integer maxOpen) {
        String value = maxOpen == null ? null : String.valueOf(maxOpen);
        return sheets.record(sheetId, user, Sheet.MAX_OPEN, null, value, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.MAX_OPEN, "value=" + (value == null ? "" : value)));
    }

    /** Change one of the sheet's score thresholds (score-mid, score-high; null: blank). Not dated; no figure moves. */
    @Transactional
    public Sheet setScoreThreshold(String sheetId, String user, String key, Integer threshold) {
        String value = threshold == null ? null : String.valueOf(threshold);
        return sheets.record(sheetId, user, key, null, value, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + key, "value=" + (value == null ? "" : value)));
    }

    /**
     * Switch the sheet's score log ("on"; null or blank: off). Not dated; no figure moves. Anything
     * else is refused (400) before anything is saved.
     */
    @Transactional
    public Sheet setScoreLog(String sheetId, String user, String scoreLog) {
        String value = scoreLogValue(scoreLog);
        return sheets.record(sheetId, user, Sheet.SCORE_LOG, null, value, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.SCORE_LOG, "value=" + (value == null ? "" : value)));
    }

    /** The score log switch as it is recorded: "on", or null (off) for blank; anything else refused (400). */
    private static String scoreLogValue(String scoreLog) {
        String value = scoreLog == null || scoreLog.isBlank() ? null : scoreLog.trim();
        if (value != null && !"on".equals(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "score-log is on or blank");
        }
        return value;
    }

    /** Change the sheet's escalation gap in days (null: off). Not dated; no figure moves. */
    @Transactional
    public Sheet setEscalateAfter(String sheetId, String user, Integer escalateAfter) {
        String value = escalateAfter == null ? null : String.valueOf(escalateAfter);
        return sheets.record(sheetId, user, Sheet.ESCALATE_AFTER, null, value, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.ESCALATE_AFTER, "value=" + (value == null ? "" : value)));
    }

    /**
     * Change the sheet's entry date (null: off): while set, a new claim with no date given takes it in
     * place of the sheet's today. Not dated; no figure moves.
     */
    @Transactional
    public Sheet setEntryDate(String sheetId, String user, LocalDate entryDate) {
        String value = entryDate == null ? null : entryDate.toString();
        return sheets.record(sheetId, user, Sheet.ENTRY_DATE, null, value, false, () -> audit.change(
                "SETTING_CHANGED", sheetId, user, "key=" + Sheet.ENTRY_DATE, "value=" + (value == null ? "" : value)));
    }

    /** Each of the sheet's grades (A, B, C, then those added), in order, and whether it is retired on the sheet. */
    @Transactional
    public Map<String, Boolean> gradesRetired(String sheetId, String user) {
        Sheet sheet = sheets.load(sheetId, user);
        Map<String, Boolean> out = new LinkedHashMap<>();
        for (String grade : sheet.getGrades()) {
            out.put(grade, sheet.isGradeRetired(grade));
        }
        return out;
    }

    /**
     * Retire a grade: it can no longer be chosen for a new person or in an edit; the people on it
     * keep it. Refused (400) for a grade that is not one of the sheet's, and (409) for one already retired.
     */
    @Transactional
    public Sheet retireGrade(String sheetId, String user, String grade) {
        if (!sheets.load(sheetId, user).hasGrade(grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such grade.");
        }
        if (sheets.load(sheetId, user).isGradeRetired(grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Grade " + grade + " is already retired.");
        }
        return sheets.record(sheetId, user, Sheet.gradeRetiredKey(grade), null, "yes", false,
                () -> audit.change("GRADE_RETIRED", sheetId, user, "grade=" + grade));
    }

    /**
     * Add a grade to the sheet: a code of one to three capital letters (surrounding spaces ignored)
     * not yet one of its grades. Refused (400) for any other code and (409) for one it already has.
     * It is then a grade like A, B and C: in every grade select, the summary, the rates and the rate
     * calendar.
     */
    @Transactional
    public Sheet addGrade(String sheetId, String user, String code) {
        String grade = code == null ? "" : code.trim();
        if (!grade.matches(Sheet.GRADE_CODE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A grade is one to three capital letters.");
        }
        if (sheets.load(sheetId, user).hasGrade(grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Grade " + grade + " already exists.");
        }
        return sheets.record(sheetId, user, Sheet.gradeAddedKey(grade), null, "yes", false,
                () -> audit.change("GRADE_ADDED", sheetId, user, "grade=" + grade));
    }

    /** The grades terms can be set for. */
    public static final List<String> GRADES = List.of("A", "B", "C");

    /** The sheet's policy date; null when blank (the sheet's today). */
    @Transactional
    public LocalDate policyDate(String sheetId, String user) {
        return sheets.load(sheetId, user).getPolicyDate();
    }

    /** Change the sheet's policy date (null: blank); ROLLUP/TOTALS lines follow for the figures it moves. */
    @Transactional
    public Sheet setPolicyDate(String sheetId, String user, LocalDate policyDate) {
        return sheets.setPolicyDate(sheetId, user, policyDate, () -> audit.change("SETTING_CHANGED", sheetId, user,
                "key=policy-date", "value=" + (policyDate == null ? "" : policyDate.toString())));
    }

    /** The date period numbering starts from; null when off. */
    @Transactional
    public LocalDate periodNumberingFrom(String sheetId, String user) {
        return sheets.load(sheetId, user).getPeriodNumberingFrom();
    }

    /** Change the date period numbering starts from (null: off). */
    @Transactional
    public Sheet setPeriodNumberingFrom(String sheetId, String user, LocalDate from) {
        Sheet saved = sheets.setPeriodNumberingFrom(sheetId, user, from);
        audit.change("SETTING_CHANGED", sheetId, user, "key=period-numbering-from",
                "value=" + (from == null ? "" : from.toString()));
        return saved;
    }
}
