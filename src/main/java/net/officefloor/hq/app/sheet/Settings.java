package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A sheet's dated settings as recorded: for each key, its values by from-date. The value in force on a
 * date is the one with the latest from-date on or before it; before every from-date the sheet's
 * starting value (floor 1.00, late percent 0.00, terms 14 days; none for the rest).
 */
public final class Settings {

    public static final String FLOOR = "floor";
    public static final String LATE_PCT = "late-pct";
    public static final String TERMS = "terms";
    public static final String CLERK_LIMIT = "clerk-limit";
    public static final String CAP = "cap";
    public static final String PROOF_THRESHOLD = "proof-threshold";
    public static final String NOTE_THRESHOLD = "note-threshold";
    /** The proof kinds: a comma separated list of kinds (receipt, photo), not dated; none: no kind needed. */
    public static final String PROOF_KINDS = "proof-kinds";
    /** The review threshold: an amount (two decimals), dated like the floor; none: no review. */
    public static final String REVIEW_THRESHOLD = "review-threshold";
    /** Grace days: a whole number, not dated; none: off. */
    public static final String GRACE_DAYS = "grace-days";
    /** Escalation gap: a whole number of days, not dated; none: off. */
    public static final String ESCALATE_AFTER = "escalate-after";
    /** Review SLA: a whole number of days, not dated; none: no SLA (no REVIEW claim is late). */
    public static final String REVIEW_SLA = "review-sla";
    /** Pending SLA: a whole number of days, not dated; none: no SLA (no PENDING claim is late). */
    public static final String PENDING_SLA = "pending-sla";
    /** The maximum of open claims per person: a whole number, not dated; none: no maximum. */
    public static final String MAX_OPEN = "max-open";
    /** The score bands' mid threshold: a whole number (may be negative), not dated; none: no bands. */
    public static final String SCORE_MID = "score-mid";
    /** The score bands' high threshold: a whole number (may be negative), not dated; none: no bands. */
    public static final String SCORE_HIGH = "score-high";
    /** The score log switch: on, or blank (off), not dated. While on, a change of today writes a SCORE line per person. */
    public static final String SCORE_LOG = "score-log";
    public static final String ON = "on";
    /** A grade's grace days: grace-&lt;grade&gt;, a whole number, dated; none: no grace. */
    public static final String GRADE_GRACE_PREFIX = "grace-";
    /** Entry date: a date, not dated; none: off (a new claim's default date is the sheet's today). */
    public static final String ENTRY_DATE = "entry-date";
    /** The pot: an amount (two decimals), not dated; none: no pot (pool members show no cut). */
    public static final String POT = "pot";
    /** The alert threshold: an amount (two decimals), not dated; none: off (no ALERT lines). */
    public static final String ALERT_THRESHOLD = "alert-threshold";
    /** The fiscal year start month: 1 to 12, not dated; none: 1 (January). */
    public static final String FISCAL_START_MONTH = "fiscal-start-month";
    public static final int START_FISCAL_START_MONTH = 1;
    /** The default grade: A, B or C, not dated; none: A. A person added by the quick-add bar, or by an import line with a blank grade, gets it. */
    public static final String DEFAULT_GRADE = "default-grade";
    public static final String START_DEFAULT_GRADE = "A";
    /** The rounding mode: half-up or half-even, dated like the floor; none: the policy date decides. */
    public static final String ROUNDING = "rounding";
    public static final String HALF_UP = "half-up";
    public static final String HALF_EVEN = "half-even";

    /** The policy settings, versioned together: every change to one of them is a new policy version. */
    public static final java.util.Set<String> POLICY_KEYS = java.util.Set.of(ROUNDING, FLOOR, CAP, TERMS, LATE_PCT, CLERK_LIMIT);

    /** The policy version in force on a date: how many versions have a from-date on or before it (none: always counts). */
    public static int policyVersionOn(List<LocalDate> versionFroms, LocalDate on) {
        int n = 0;
        for (LocalDate f : versionFroms) {
            if (f == null || (on != null && !f.isAfter(on))) {
                n++;
            }
        }
        return n;
    }

    /** The actions of the permission matrix: each its own undated setting, perm-<action>. */
    public static final List<String> PERM_ACTIONS = List.of("open", "settle", "void", "reassign", "close", "reopen", "today");
    public static final String PERM_PREFIX = "perm-";

    /** The from-date an undated setting is recorded at: in force on every date. */
    public static final LocalDate UNDATED = LocalDate.of(1, 1, 1);

    public static final BigDecimal START_FLOOR = new BigDecimal("1.00");
    public static final BigDecimal START_LATE_PCT = new BigDecimal("0.00");
    public static final int START_TERMS = 14;

    public static final Settings NONE = new Settings(List.of());

    /** One recorded value: from its from-date (none when the setting allows none). */
    public record Entry(LocalDate from, String value) {
    }

    private final Map<String, List<Entry>> byKey = new LinkedHashMap<>();

    public Settings(List<SheetSetting> recorded) {
        for (SheetSetting s : recorded) {
            byKey.computeIfAbsent(s.getKey(), k -> new ArrayList<>()).add(new Entry(s.getFrom(), s.getValue()));
        }
        byKey.values().forEach(l -> l.sort((a, b) -> a.from().compareTo(b.from())));
    }

    /** Every recorded value, by key, each list in from-date order. */
    public Map<String, List<Entry>> recorded() {
        return byKey;
    }

    /** The recorded value in force on a date; none when nothing is recorded on or before it (or it is blank). */
    public String valueOn(String key, LocalDate on) {
        String value = null;
        for (Entry e : byKey.getOrDefault(key, List.of())) {
            if (on != null && e.from().isAfter(on)) {
                break;
            }
            value = e.value();
        }
        return value == null || value.isBlank() ? null : value;
    }

    public BigDecimal floorOn(LocalDate on) {
        String v = valueOn(FLOOR, on);
        return v == null ? START_FLOOR : new BigDecimal(v).setScale(2);
    }

    /** The rounding mode in force on a date; none: none set (the policy date decides). */
    public java.math.RoundingMode roundingOn(LocalDate on) {
        String v = on == null ? null : valueOn(ROUNDING, on);
        if (HALF_UP.equals(v)) {
            return java.math.RoundingMode.HALF_UP;
        }
        if (HALF_EVEN.equals(v)) {
            return java.math.RoundingMode.HALF_EVEN;
        }
        return null;
    }

    public BigDecimal latePctOn(LocalDate on) {
        String v = valueOn(LATE_PCT, on);
        return v == null ? START_LATE_PCT : new BigDecimal(v).setScale(2);
    }

    public int termsOn(LocalDate on) {
        String v = valueOn(TERMS, on);
        return v == null ? START_TERMS : Integer.parseInt(v);
    }

    /** A grade's own terms in force on a date; none: the sheet's terms then. */
    public Integer gradeTermsOn(String grade, LocalDate on) {
        String v = valueOn(TERMS + "-" + grade, on);
        return v == null ? null : Integer.valueOf(v);
    }

    /** The terms (days) for a grade on a date: its own in force then, else the sheet's. */
    public int termsFor(String grade, LocalDate on) {
        Integer own = grade == null ? null : gradeTermsOn(grade, on);
        return own != null ? own : termsOn(on);
    }

    /** A grade's grace days in force on a date (setting grace-&lt;grade&gt;, dated); none: no grace. */
    public Integer gradeGraceOn(String grade, LocalDate on) {
        if (grade == null) {
            return null;
        }
        String v = valueOn(GRADE_GRACE_PREFIX + grade, on);
        return v == null ? null : Integer.valueOf(v);
    }

    /** The clerk limit in force on a date; none: no limit. */
    public BigDecimal clerkLimitOn(LocalDate on) {
        String v = valueOn(CLERK_LIMIT, on);
        return v == null ? null : new BigDecimal(v).setScale(2);
    }

    /** A grade's own clerk limit in force on a date (setting clerk-limit-&lt;grade&gt;, dated); none: the sheet's. */
    public BigDecimal gradeClerkLimitOn(String grade, LocalDate on) {
        if (grade == null) {
            return null;
        }
        String v = valueOn(CLERK_LIMIT + "-" + grade, on);
        return v == null ? null : new BigDecimal(v).setScale(2);
    }

    /** The clerk limit for a grade on a date: the grade's own in force then when set, else the sheet's. */
    public BigDecimal clerkLimitFor(String grade, LocalDate on) {
        BigDecimal own = gradeClerkLimitOn(grade, on);
        return own != null ? own : clerkLimitOn(on);
    }

    /** The cap in force on a date; none: no cap. */
    public BigDecimal capOn(LocalDate on) {
        String v = valueOn(CAP, on);
        return v == null ? null : new BigDecimal(v).setScale(2);
    }

    /** The roles an action of the permission matrix is given to (comma separated); none: its standing rule. */
    public String permRoles(String action) {
        return valueOn(PERM_PREFIX + action, null);
    }

    /** The proof threshold in force on a date; none: no threshold. */
    public BigDecimal proofThresholdOn(LocalDate on) {
        String v = valueOn(PROOF_THRESHOLD, on);
        return v == null ? null : new BigDecimal(v).setScale(2);
    }

    /** A grade's own proof threshold in force on a date (setting proof-threshold-&lt;grade&gt;, dated); none: the sheet's. */
    public BigDecimal gradeProofThresholdOn(String grade, LocalDate on) {
        if (grade == null) {
            return null;
        }
        String v = valueOn(PROOF_THRESHOLD + "-" + grade, on);
        return v == null ? null : new BigDecimal(v).setScale(2);
    }

    /** The proof threshold for a grade on a date: the grade's own in force then when set, else the sheet's. */
    public BigDecimal proofThresholdFor(String grade, LocalDate on) {
        BigDecimal own = gradeProofThresholdOn(grade, on);
        return own != null ? own : proofThresholdOn(on);
    }

    /** The sheet's proof kinds (not dated), in the order listed; none set: empty. */
    public List<String> proofKinds() {
        String v = valueOn(PROOF_KINDS, null);
        return v == null ? List.of() : java.util.Arrays.stream(v.split(",")).map(String::trim)
                .filter(k -> !k.isEmpty()).toList();
    }

    /** The note threshold in force on a date; none: no threshold. */
    public BigDecimal noteThresholdOn(LocalDate on) {
        String v = valueOn(NOTE_THRESHOLD, on);
        return v == null ? null : new BigDecimal(v).setScale(2);
    }

    /** The review threshold in force on a date; none: no threshold. */
    public BigDecimal reviewThresholdOn(LocalDate on) {
        String v = valueOn(REVIEW_THRESHOLD, on);
        return v == null ? null : new BigDecimal(v).setScale(2);
    }

    /** The sheet's grace days (not dated); none: off. */
    public Integer graceDays() {
        String v = valueOn(GRACE_DAYS, null);
        return v == null ? null : Integer.valueOf(v);
    }

    /** The sheet's escalation gap in days (not dated); none: off. */
    public Integer escalateAfter() {
        String v = valueOn(ESCALATE_AFTER, null);
        return v == null ? null : Integer.valueOf(v);
    }

    /** The sheet's review SLA in days (not dated); none: no SLA. */
    public Integer reviewSla() {
        String v = valueOn(REVIEW_SLA, null);
        return v == null ? null : Integer.valueOf(v);
    }

    /** The sheet's pending SLA in days (not dated); none: no SLA. */
    public Integer pendingSla() {
        String v = valueOn(PENDING_SLA, null);
        return v == null ? null : Integer.valueOf(v);
    }

    /** The sheet's maximum of open (OPEN or PENDING) claims per person (not dated); none: no maximum. */
    public Integer maxOpen() {
        String v = valueOn(MAX_OPEN, null);
        return v == null ? null : Integer.valueOf(v);
    }

    /** The sheet's score mid threshold (not dated); none: no bands. */
    public Integer scoreMid() {
        String v = valueOn(SCORE_MID, null);
        return v == null ? null : Integer.valueOf(v);
    }

    /** The sheet's score high threshold (not dated); none: no bands. */
    public Integer scoreHigh() {
        String v = valueOn(SCORE_HIGH, null);
        return v == null ? null : Integer.valueOf(v);
    }

    /** Whether the score log is on (not dated). */
    public boolean scoreLog() {
        return ON.equals(valueOn(SCORE_LOG, null));
    }

    /** The sheet's entry date (not dated); none: off. */
    public LocalDate entryDate() {
        String v = valueOn(ENTRY_DATE, null);
        return v == null ? null : LocalDate.parse(v);
    }

    /** The sheet's pot (not dated); none: no pot. */
    public BigDecimal pot() {
        String v = valueOn(POT, null);
        return v == null ? null : new BigDecimal(v).setScale(2);
    }

    /** The sheet's alert threshold (not dated); none: off. */
    public BigDecimal alertThreshold() {
        String v = valueOn(ALERT_THRESHOLD, null);
        return v == null ? null : new BigDecimal(v).setScale(2);
    }

    /** The sheet's fiscal year start month, 1 to 12 (not dated); none: 1. */
    public int fiscalStartMonth() {
        String v = valueOn(FISCAL_START_MONTH, null);
        return v == null ? START_FISCAL_START_MONTH : Integer.parseInt(v);
    }

    /** The sheet's default grade as recorded (not dated); none: blank (A in force). */
    public String defaultGradeRecorded() {
        return valueOn(DEFAULT_GRADE, null);
    }

    /** The sheet's default grade in force (not dated): the recorded one, else A. */
    public String defaultGrade() {
        String v = defaultGradeRecorded();
        return v == null ? START_DEFAULT_GRADE : v;
    }

    /** The calendar year in which the first day of the fiscal year containing this date falls. */
    public int fiscalYearOf(LocalDate on) {
        return on.getMonthValue() >= fiscalStartMonth() ? on.getYear() : on.getYear() - 1;
    }
}
