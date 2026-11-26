package net.officefloor.hq.app.setting;

import net.officefloor.hq.app.role.RoleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.sheet.SettingValue;
import net.officefloor.hq.app.sheet.Sheet;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's settings: read them, and save them. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/settings")
public class SettingController {

    /** The keys a save may name. */
    static final String CLERK_LIMIT = "clerk-limit";
    static final String FLOOR = "floor";
    static final String TERMS = "terms";
    static final String LATE_PCT = "late-pct";
    static final String POLICY_DATE = "policy-date";
    static final String PERIOD_NUMBERING_FROM = "period-numbering-from";
    static final String CAP = "cap";
    static final String PROOF_THRESHOLD = "proof-threshold";
    static final String NOTE_THRESHOLD = "note-threshold";
    /** The review threshold: an amount, two decimals (blank: none); dated. */
    static final String REVIEW_THRESHOLD = "review-threshold";
    /** The rounding mode: half-up or half-even (blank: none, the policy date decides); dated. */
    static final String ROUNDING = "rounding";
    /** The rounding modes a save may give. */
    static final Set<String> ROUNDING_MODES = Set.of("half-up", "half-even");
    /** Grace days: a whole number (blank: off); not dated. */
    static final String GRACE_DAYS = "grace-days";
    /** The escalation gap: a whole number of days (blank: off); not dated. */
    static final String ESCALATE_AFTER = "escalate-after";
    /** The maximum of open claims per person: a whole number (blank: none); not dated. */
    static final String MAX_OPEN = "max-open";
    /** The mid score threshold: a whole number (blank: none); not dated. */
    static final String SCORE_MID = "score-mid";
    /** The high score threshold: a whole number (blank: none); not dated. */
    static final String SCORE_HIGH = "score-high";
    /** The score log switch: on (blank: off); not dated. */
    static final String SCORE_LOG = "score-log";
    /** The review SLA: a whole number of days (blank: none); not dated. */
    static final String REVIEW_SLA = "review-sla";
    /** The pending SLA: a whole number of days (blank: none); not dated. */
    static final String PENDING_SLA = "pending-sla";
    /** The entry date: a date (blank: off); not dated. */
    static final String ENTRY_DATE = "entry-date";
    /** The pot: an amount, two decimals (blank: none); not dated. */
    static final String POT = "pot";
    /** The alert threshold: an amount, two decimals (blank: off); not dated. */
    static final String ALERT_THRESHOLD = "alert-threshold";
    /** The fiscal year's start month: 1 to 12 (blank: 1); not dated. */
    static final String FISCAL_START_MONTH = "fiscal-start-month";
    /** The proof kinds: a comma separated list of receipt and photo (blank: none); not dated. */
    static final String PROOF_KINDS = "proof-kinds";
    /** The kinds a proof-kinds list may name. */
    static final Set<String> KINDS = Set.copyOf(net.officefloor.hq.app.claim.ProofKind.ALL);
    /** The default grade: one of the sheet's grades (blank: A); not dated. */
    static final String DEFAULT_GRADE = "default-grade";
    /** The parent sheet: a sheet id (blank: none); not dated. */
    static final String PARENT = "parent";
    /** A grade's own terms: {@code terms-<grade>}. */
    static final String TERMS_A = "terms-A";
    static final String TERMS_B = "terms-B";
    static final String TERMS_C = "terms-C";
    /** A grade's grace days: {@code grace-<grade>} (blank: none); dated. */
    static final String GRACE_A = "grace-A";
    static final String GRACE_B = "grace-B";
    static final String GRACE_C = "grace-C";
    /** A grade's proof threshold: {@code proof-threshold-<grade>} (blank: none, the sheet's); dated. */
    static final String PROOF_THRESHOLD_A = "proof-threshold-A";
    static final String PROOF_THRESHOLD_B = "proof-threshold-B";
    static final String PROOF_THRESHOLD_C = "proof-threshold-C";
    /** A grade's clerk limit: {@code clerk-limit-<grade>} (blank: none, the sheet's); dated. */
    static final String CLERK_LIMIT_A = "clerk-limit-A";
    static final String CLERK_LIMIT_B = "clerk-limit-B";
    static final String CLERK_LIMIT_C = "clerk-limit-C";
    /** A permission matrix entry: {@code perm-<action>}. */
    static final String PERM = "perm-";
    /** The roles an entry may list. */
    static final Set<String> ROLES = Set.of("clerk", "steward");
    /** The keys whose values are dated (recorded from a from-date). */
    static final Set<String> DATED = Set.of(CLERK_LIMIT, FLOOR, TERMS, LATE_PCT, TERMS_A, TERMS_B, TERMS_C, CAP, PROOF_THRESHOLD, NOTE_THRESHOLD, GRACE_A, GRACE_B, GRACE_C, PROOF_THRESHOLD_A, PROOF_THRESHOLD_B, PROOF_THRESHOLD_C, ROUNDING, REVIEW_THRESHOLD, CLERK_LIMIT_A, CLERK_LIMIT_B, CLERK_LIMIT_C);

    /**
     * The settings as the form submits them. {@code keys} names the settings to save (when absent,
     * the clerk limit alone); the others are left as they are. The clerk limit is 0.00 or more
     * with at most two decimals, or null for no limit; the floor is 0.00 or more with at most two
     * decimals, and required when saved; the terms are a whole number of days, 0 or more, and
     * required when saved. {@code from} gives a dated key's from-date (absent: the sheet's today);
     * the policy date and period numbering from are not dated. {@code permissions} gives, by action,
     * each saved {@code perm-<action>} entry: blank (the standing rule) or a comma separated list of
     * roles (clerk, steward); not dated. Anything else is refused (400).
     */
    public record SettingsForm(
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal clerkLimit,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal floor,
            @Min(0) @Max(36500) Integer terms,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal latePct,
            LocalDate policyDate,
            LocalDate periodNumberingFrom,
            @Min(0) @Max(36500) Integer termsA,
            @Min(0) @Max(36500) Integer termsB,
            @Min(0) @Max(36500) Integer termsC,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal cap,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal proofThreshold,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal noteThreshold,
            @Min(0) @Max(36500) Integer graceDays,
            @Min(0) @Max(36500) Integer escalateAfter,
            @Min(0) @Max(36500) Integer reviewSla,
            LocalDate entryDate,
            @Min(0) @Max(36500) Integer graceA,
            @Min(0) @Max(36500) Integer graceB,
            @Min(0) @Max(36500) Integer graceC,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal proofThresholdA,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal proofThresholdB,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal proofThresholdC,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal pot,
            @Size(max = 100) @jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9_.-]*") String parent,
            @Min(1) @Max(12) Integer fiscalStartMonth,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal alertThreshold,
            String rounding,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal reviewThreshold,
            @Size(max = 100) String proofKinds,
            @Size(max = 10) String defaultGrade,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal clerkLimitA,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal clerkLimitB,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal clerkLimitC,
            @Min(-1000000000) @Max(1000000000) Integer scoreMid,
            @Min(-1000000000) @Max(1000000000) Integer scoreHigh,
            @Size(max = 10) String scoreLog,
            @Min(0) @Max(1000000) Integer maxOpen,
            @Min(0) @Max(36500) Integer pendingSla,
            Set<@NotBlank String> keys,
            Map<String, LocalDate> from,
            Map<String, String> permissions,
            @NotBlank @Size(max = 100) String user) {

        Set<String> saved() {
            return keys == null ? Set.of(CLERK_LIMIT) : keys;
        }

        @AssertTrue(message = "only clerk-limit, clerk-limit-<grade>, floor, terms, terms-<grade>, late-pct, policy-date, period-numbering-from, cap, proof-threshold, note-threshold, grace-days, escalate-after, max-open, grace-<grade>, proof-threshold-<grade>, entry-date, pot, parent, fiscal-start-month, alert-threshold, rounding, review-threshold, review-sla, pending-sla, score-mid, score-high, score-log, proof-kinds and default-grade can be saved")
        public boolean isKnownKeys() {
            Set<String> known = new java.util.HashSet<>(Set.of(CLERK_LIMIT, FLOOR, TERMS, LATE_PCT, POLICY_DATE,
                    PERIOD_NUMBERING_FROM, TERMS_A, TERMS_B, TERMS_C, CAP, PROOF_THRESHOLD, NOTE_THRESHOLD, GRACE_DAYS, ESCALATE_AFTER, MAX_OPEN, ENTRY_DATE, GRACE_A, GRACE_B, GRACE_C,
                    PROOF_THRESHOLD_A, PROOF_THRESHOLD_B, PROOF_THRESHOLD_C, POT, PARENT, FISCAL_START_MONTH, ALERT_THRESHOLD, ROUNDING, REVIEW_THRESHOLD, REVIEW_SLA, PENDING_SLA, PROOF_KINDS, DEFAULT_GRADE, CLERK_LIMIT_A, CLERK_LIMIT_B, CLERK_LIMIT_C, SCORE_MID, SCORE_HIGH, SCORE_LOG));
            Sheet.PERMISSION_ACTIONS.forEach(a -> known.add(PERM + a));
            return known.containsAll(saved());
        }

        /** Each saved permission entry, by action: its roles normalised (none: blank, the standing rule). */
        Map<String, String> savedPermissions() {
            Map<String, String> out = new LinkedHashMap<>();
            for (String action : Sheet.PERMISSION_ACTIONS) {
                if (saved().contains(PERM + action)) {
                    out.put(action, normalisedRoles(permissions == null ? null : permissions.get(action)));
                }
            }
            return out;
        }

        @AssertTrue(message = "a permission entry is blank or a comma separated list of the roles clerk and steward")
        public boolean isPermissionsValid() {
            for (String action : Sheet.PERMISSION_ACTIONS) {
                if (!saved().contains(PERM + action)) continue;
                String v = permissions == null ? null : permissions.get(action);
                if (v == null || v.isBlank()) continue;
                for (String part : v.split(",", -1)) {
                    if (!ROLES.contains(part.strip())) return false;
                }
            }
            return true;
        }

        /** The from-date given for each dated key (none: the sheet's today). */
        Map<String, LocalDate> froms() {
            Map<String, LocalDate> out = new LinkedHashMap<>();
            if (from != null) {
                from.forEach((k, d) -> {
                    if (d != null) out.put(k, d);
                });
            }
            return out;
        }

        @AssertTrue(message = "only the clerk limit, a grade's clerk limit, floor, terms, a grade's terms, late percent, cap, proof threshold, note threshold, a grade's grace, a grade's proof threshold, the rounding mode and the review threshold take a from-date")
        public boolean isDatedFroms() {
            return DATED.containsAll(froms().keySet());
        }

        /** An entry's roles as stored: each trimmed, joined by commas; blank: none. */
        private static String normalisedRoles(String v) {
            if (v == null || v.isBlank()) return null;
            return String.join(",", java.util.Arrays.stream(v.split(",")).map(String::strip).toList());
        }

        /** The rounding mode as stored: half-up or half-even; blank: none. */
        String roundingValue() {
            return rounding == null || rounding.isBlank() ? null : rounding.strip();
        }

        @AssertTrue(message = "a rounding mode is blank, half-up or half-even")
        public boolean isRoundingValid() {
            String v = roundingValue();
            return v == null || ROUNDING_MODES.contains(v);
        }

        /** The proof kinds as stored: each trimmed, repeats dropped, joined by commas; blank: none. */
        String proofKindsValue() {
            if (proofKinds == null || proofKinds.isBlank()) return null;
            return String.join(",", java.util.Arrays.stream(proofKinds.split(",")).map(String::strip).distinct().toList());
        }

        @AssertTrue(message = "proof kinds are blank or a comma separated list of the kinds receipt and photo")
        public boolean isProofKindsValid() {
            if (!saved().contains(PROOF_KINDS) || proofKinds == null || proofKinds.isBlank()) return true;
            for (String part : proofKinds.split(",", -1)) {
                if (!KINDS.contains(part.strip())) return false;
            }
            return true;
        }

        /** The default grade as stored: A, B or C; blank: none (A). */
        String defaultGradeValue() {
            return defaultGrade == null || defaultGrade.isBlank() ? null : defaultGrade.strip();
        }

        @AssertTrue(message = "a default grade is blank or a grade code (the sheet's grades are checked on save)")
        public boolean isDefaultGradeValid() {
            String v = defaultGradeValue();
            return !saved().contains(DEFAULT_GRADE) || v == null || v.matches("[A-Z]{1,3}");
        }

        /** The score log switch as given: on; blank: off. */
        boolean scoreLogValue() {
            return scoreLog != null && !scoreLog.isBlank();
        }

        @AssertTrue(message = "the score log is blank or on")
        public boolean isScoreLogValid() {
            return !saved().contains(SCORE_LOG) || scoreLog == null || scoreLog.isBlank() || "on".equals(scoreLog.strip());
        }

        @AssertTrue(message = "a saved late percent needs a value")
        public boolean isLatePctGiven() {
            return !saved().contains(LATE_PCT) || latePct != null;
        }

        @AssertTrue(message = "saved terms need a value")
        public boolean isTermsGiven() {
            return !saved().contains(TERMS) || terms != null;
        }

        @AssertTrue(message = "a saved floor needs a value")
        public boolean isFloorGiven() {
            return !saved().contains(FLOOR) || floor != null;
        }
    }

    /**
     * The settings; {@code clerkLimit} is null when there is no limit, {@code policyDate} null when
     * none is set (the sheet's today is the policy date); {@code gradeTerms} each grade's own terms
     * (null: the grade uses the sheet's terms); {@code cap} null when there is no cap; {@code proofThreshold} and {@code noteThreshold} null when there is none. Each figure is
     * the value in force on the sheet's today; {@code dated} lists every recorded value of each dated
     * key, by from-date (before the first, the floor is 1.00, the late percent 0.00, the terms 14, the
     * others none). {@code policyVersion} is the current policy version (the number of changes made to
     * the policy settings: the rounding mode, floor, cap, terms, late percent and clerk limit; 0 before
     * the first), and {@code policyVersions} each of them in the order made.
     */
    public record SettingsView(String clerkLimit, String floor, int terms, String latePct, LocalDate policyDate,
                               LocalDate periodNumberingFrom, Map<String, Integer> gradeTerms, String cap,
                               String proofThreshold, String noteThreshold, Map<String, List<DatedValue>> dated,
                               Map<String, String> permissions, Integer graceDays, LocalDate entryDate,
                               String pot, String parent, int fiscalStartMonth, String alertThreshold,
                               String reviewThreshold, Integer escalateAfter, Integer reviewSla,
                               String proofKinds, String defaultGrade, Integer scoreMid, Integer scoreHigh,
                               boolean scoreLog, Integer maxOpen, Integer pendingSla,
                               int policyVersion, List<PolicyVersionView> policyVersions) {
        static SettingsView of(Sheet sheet) {
            return new SettingsView(
                    sheet.getClerkLimit() == null ? null : sheet.getClerkLimit().toPlainString(),
                    sheet.getFloor().toPlainString(),
                    sheet.getTerms(),
                    sheet.getLatePct().toPlainString(),
                    sheet.getPolicyDate(),
                    sheet.getPeriodNumberingFrom(),
                    gradeTermsOf(sheet),
                    sheet.getCap() == null ? null : sheet.getCap().toPlainString(),
                    sheet.getProofThreshold() == null ? null : sheet.getProofThreshold().toPlainString(),
                    sheet.getNoteThreshold() == null ? null : sheet.getNoteThreshold().toPlainString(),
                    datedOf(sheet),
                    sheet.getPermissions(),
                    sheet.getGraceDays(),
                    sheet.getEntryDate(),
                    sheet.getPot() == null ? null : sheet.getPot().toPlainString(),
                    sheet.getParentId(),
                    sheet.getFiscalStartMonth(),
                    sheet.getAlertThreshold() == null ? null : sheet.getAlertThreshold().toPlainString(),
                    sheet.getReviewThreshold() == null ? null : sheet.getReviewThreshold().toPlainString(),
                    sheet.getEscalateAfter(),
                    sheet.getReviewSla(),
                    sheet.getProofKinds(),
                    sheet.getDefaultGrade(),
                    sheet.getScoreMid(),
                    sheet.getScoreHigh(),
                    sheet.isScoreLog(),
                    sheet.getMaxOpen(),
                    sheet.getPendingSla(),
                    sheet.getPolicyVersion(),
                    sheet.getPolicyVersions().stream()
                            .map(v -> new PolicyVersionView(v.getNumber(), v.getKey(), v.getFrom())).toList());
        }

        private static Map<String, List<DatedValue>> datedOf(Sheet sheet) {
            Map<String, List<DatedValue>> out = new LinkedHashMap<>();
            for (SettingValue v : sheet.getSettingValues()) {
                out.computeIfAbsent(v.getKey(), k -> new ArrayList<>()).add(new DatedValue(v.getFrom(), v.getValue()));
            }
            return out;
        }

        private static Map<String, Integer> gradeTermsOf(Sheet sheet) {
            Map<String, Integer> out = new LinkedHashMap<>();
            for (String grade : sheet.gradeList()) {
                out.put(grade, sheet.getGradeTerms(grade));
            }
            return out;
        }
    }

    /** A policy version: its number, the policy setting it changed, and its from-date (null: it counts on every date). */
    public record PolicyVersionView(int number, String key, LocalDate from) {}

    /** A dated setting's value (null: none) recorded from a date. */
    public record DatedValue(LocalDate from, String value) {}

    private final SettingService service;

    private final RoleService roles;

    public SettingController(SettingService service, RoleService roles) {
        this.roles = roles;
        this.service = service;
    }

    @GetMapping
    public SettingsView get(@PathVariable String sheetId) {
        return SettingsView.of(service.get(sheetId));
    }

    @PutMapping
    public SettingsView save(@PathVariable String sheetId, @Valid @RequestBody SettingsForm form) {
        roles.requireEditor(sheetId, form.user());
        Set<String> keys = form.saved();
        return SettingsView.of(service.save(sheetId, form.user(), new SettingService.SettingsChange(
                keys.contains(CLERK_LIMIT), form.clerkLimit(), keys.contains(FLOOR), form.floor(),
                keys.contains(TERMS), form.terms(), keys.contains(LATE_PCT), form.latePct(),
                keys.contains(POLICY_DATE), form.policyDate(),
                keys.contains(PERIOD_NUMBERING_FROM), form.periodNumberingFrom(),
                gradeTerms(keys, form), keys.contains(CAP), form.cap(),
                keys.contains(PROOF_THRESHOLD), form.proofThreshold(),
                keys.contains(NOTE_THRESHOLD), form.noteThreshold(), form.froms(),
                form.savedPermissions(), keys.contains(GRACE_DAYS), form.graceDays(),
                keys.contains(ENTRY_DATE), form.entryDate(), gradeGrace(keys, form),
                gradeProofThreshold(keys, form), keys.contains(POT), form.pot(),
                keys.contains(PARENT), form.parent() == null || form.parent().isBlank() ? null : form.parent().strip(),
                keys.contains(FISCAL_START_MONTH), form.fiscalStartMonth(),
                keys.contains(ALERT_THRESHOLD), form.alertThreshold(),
                keys.contains(ROUNDING), form.roundingValue(),
                keys.contains(REVIEW_THRESHOLD), form.reviewThreshold(),
                keys.contains(ESCALATE_AFTER), form.escalateAfter(),
                keys.contains(REVIEW_SLA), form.reviewSla(),
                keys.contains(PROOF_KINDS), form.proofKindsValue(),
                keys.contains(DEFAULT_GRADE), form.defaultGradeValue(),
                gradeClerkLimit(keys, form),
                keys.contains(SCORE_MID), form.scoreMid(),
                keys.contains(SCORE_HIGH), form.scoreHigh(),
                keys.contains(SCORE_LOG), form.scoreLogValue(),
                keys.contains(MAX_OPEN), form.maxOpen(),
                keys.contains(PENDING_SLA), form.pendingSla())));
    }

    /** The grades whose grace days the save names, each with its value (null: none). */
    private static Map<String, Integer> gradeGrace(Set<String> keys, SettingsForm form) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (keys.contains(GRACE_A)) out.put("A", form.graceA());
        if (keys.contains(GRACE_B)) out.put("B", form.graceB());
        if (keys.contains(GRACE_C)) out.put("C", form.graceC());
        return out;
    }

    /** The grades whose proof threshold the save names, each with its value (null: none, the sheet's). */
    private static Map<String, BigDecimal> gradeProofThreshold(Set<String> keys, SettingsForm form) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        if (keys.contains(PROOF_THRESHOLD_A)) out.put("A", form.proofThresholdA());
        if (keys.contains(PROOF_THRESHOLD_B)) out.put("B", form.proofThresholdB());
        if (keys.contains(PROOF_THRESHOLD_C)) out.put("C", form.proofThresholdC());
        return out;
    }

    /** The grades whose clerk limit the save names, each with its value (null: none, the sheet's). */
    private static Map<String, BigDecimal> gradeClerkLimit(Set<String> keys, SettingsForm form) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        if (keys.contains(CLERK_LIMIT_A)) out.put("A", form.clerkLimitA());
        if (keys.contains(CLERK_LIMIT_B)) out.put("B", form.clerkLimitB());
        if (keys.contains(CLERK_LIMIT_C)) out.put("C", form.clerkLimitC());
        return out;
    }

    /** The grades whose own terms the save names, each with its value (null: use the sheet's terms). */
    private static Map<String, Integer> gradeTerms(Set<String> keys, SettingsForm form) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (keys.contains(TERMS_A)) out.put("A", form.termsA());
        if (keys.contains(TERMS_B)) out.put("B", form.termsB());
        if (keys.contains(TERMS_C)) out.put("C", form.termsC());
        return out;
    }
}
