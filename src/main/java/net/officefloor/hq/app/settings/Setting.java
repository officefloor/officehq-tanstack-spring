package net.officefloor.hq.app.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

/** One of a sheet's settings: its value as shown (null: blank). */
@Entity
@Table(name = "sheet_setting")
@IdClass(Setting.Key.class)
public class Setting {

    public record Key(String sheetId, String key) implements Serializable {
        public Key() { this(null, null); }
    }

    /** The clerk limit: the largest due (two decimals) a clerk may settle; blank: no limit. */
    public static final String CLERK_LIMIT = "clerk-limit";

    /** The cap: the most (two decimals) a person's due-total plus their cut total comes to — their due-total is held to the cap less their cut total (not below 0.00), any more is their excess; blank: no cap. */
    public static final String CAP = "cap";

    /** The pot: an amount (two decimals) cut between each balanced pool's members by share; blank: none. Not dated. */
    public static final String POT = "pot";

    /** The alert threshold: an amount (two decimals); after a change's roll-up lines, an ALERT is written for each
     *  person whose due-total went from at or below it (or none) to above it; blank: off. Not dated. */
    public static final String ALERT_THRESHOLD = "alert-threshold";

    /** The cap in force: empty when blank or never set. */
    public static java.util.Optional<java.math.BigDecimal> capOf(java.util.Optional<String> value) {
        return value.filter(v -> !v.isBlank()).map(java.math.BigDecimal::new);
    }

    /** A due-total held to the cap (n/a, null, is not capped). */
    public static java.math.BigDecimal capped(java.math.BigDecimal due, java.util.Optional<java.math.BigDecimal> cap) {
        if (due == null || cap.isEmpty()) return due;
        return due.compareTo(cap.get()) > 0 ? cap.get() : due;
    }

    /** A due-total held to the cap less the person's cut total (not below 0.00): the cap covers their due-total plus
     *  their cut total (n/a, null, is not capped). */
    public static java.math.BigDecimal capped(java.math.BigDecimal due, java.util.Optional<java.math.BigDecimal> cap,
                                              java.math.BigDecimal cutTotal) {
        java.math.BigDecimal cut = cutTotal == null ? java.math.BigDecimal.ZERO : cutTotal;
        return capped(due, cap.map(c -> c.subtract(cut).max(java.math.BigDecimal.ZERO.setScale(2))));
    }

    /** A grade's own clerk limit ({@code clerk-limit-<grade>}), an amount: for a claim whose person's grade on the
     *  sheet's today has one in force on that date, it is the clerk limit in force in place of the sheet's; blank: none
     *  (the sheet's). Dated. */
    public static String clerkLimitOf(net.officefloor.hq.app.people.Grade grade) {
        return CLERK_LIMIT + "-" + grade.name();
    }

    /** Whether {@code key} is the same per-grade setting as {@code ofA} (that setting's key for grade A), for any grade
     *  code: it is that key with A replaced by a code of one to three capital letters. */
    private static boolean gradeKey(String key, String ofA) {
        String prefix = ofA.substring(0, ofA.length() - 1);
        return key != null && key.startsWith(prefix)
                && key.substring(prefix.length()).matches(net.officefloor.hq.app.people.Grade.CODE);
    }

    /** Whether a key is a grade's own clerk limit. */
    public static boolean isGradeClerkLimit(String key) {
        return gradeKey(key, clerkLimitOf(net.officefloor.hq.app.people.Grade.A));
    }

    /** The proof threshold: a claim whose due is above the threshold in force on its date cannot be settled or approved
     *  while it has no proof; blank: none. */
    public static final String PROOF_THRESHOLD = "proof-threshold";

    /** A grade's own proof threshold ({@code proof-threshold-<grade>}), an amount: for a claim whose person's grade in
     *  force on its date has one in force on that date, it is the proof threshold in force in place of the sheet's;
     *  blank: none (the sheet's). Dated. */
    public static String proofThresholdOf(net.officefloor.hq.app.people.Grade grade) {
        return PROOF_THRESHOLD + "-" + grade.name();
    }

    /** Whether a key is a grade's own proof threshold. */
    public static boolean isGradeProofThreshold(String key) {
        return gradeKey(key, proofThresholdOf(net.officefloor.hq.app.people.Grade.A));
    }

    /** The note threshold: a claim whose due is above the threshold in force on its date cannot be opened while its
     *  note is empty; blank: none. */
    public static final String NOTE_THRESHOLD = "note-threshold";

    /** The review threshold: a claim whose due is above the threshold in force on its date goes to REVIEW when opened,
     *  instead of OPEN, until a steward reviews it; blank: none. Dated. */
    public static final String REVIEW_THRESHOLD = "review-threshold";

    /** The floor: the least live due (two decimals) a claim has; never set: {@link #DEFAULT_FLOOR}. */
    public static final String FLOOR = "floor";

    /** The terms: the number of days after a claim's date by which it is due; never set: {@link #DEFAULT_TERMS}. */
    public static final String TERMS = "terms";

    /** A grade's own terms ({@code terms-<grade>}), in days; blank: the grade uses the sheet's {@link #TERMS}. */
    public static String termsOf(net.officefloor.hq.app.people.Grade grade) {
        return TERMS + "-" + grade.name();
    }

    /** Whether a key is a grade's own terms. */
    public static boolean isGradeTerms(String key) {
        return gradeKey(key, termsOf(net.officefloor.hq.app.people.Grade.A));
    }

    /** A grade's grace ({@code grace-<grade>}), in days: a claim whose person's grade in force on its date has a grace
     *  in force on that date is overdue only once its due-by plus the grace is before the sheet's today, and its late
     *  charge's 30-day boundaries count from there; blank: none. Dated. */
    public static String graceOf(net.officefloor.hq.app.people.Grade grade) {
        return "grace-" + grade.name();
    }

    /** Whether a key is a grade's grace. */
    public static boolean isGradeGrace(String key) {
        return gradeKey(key, graceOf(net.officefloor.hq.app.people.Grade.A));
    }

    /** The late percent (two decimals): charged on an overdue claim's figure for every full 30 days it is overdue;
     *  never set: {@link #DEFAULT_LATE_PCT}. */
    public static final String LATE_PCT = "late-pct";

    /** The policy date (YYYY-MM-DD): a claim dated before it rounds half up, one on or after it half to even;
     *  blank: the sheet's today. */
    public static final String POLICY_DATE = "policy-date";

    /** The rounding mode ({@code half-up} or {@code half-even}): a claim whose rounding date has one in force rounds
     *  every live figure by it in place of the policy date's rule; blank: none (the policy date decides). Dated. */
    public static final String ROUNDING = "rounding";

    /** The rounding mode values a setting accepts. */
    public static final String HALF_UP = "half-up";
    public static final String HALF_EVEN = "half-even";

    /** Period numbering from (YYYY-MM-DD): while the sheet's today is on or after it, a claim opened is numbered within
     *  its period; blank: off (sheet-wide numbers). */
    public static final String PERIOD_NUMBERING_FROM = "period-numbering-from";

    /** Grace days: a whole number of days after a period's to-date it stays open once the sheet's today moves past it;
     *  when the today is changed, every open period whose to-date plus the grace days is before it is closed; blank: off. */
    public static final String GRACE_DAYS = "grace-days";

    /** The escalation gap: a whole number of days; reminding a claim whose previous reminder was at least this many
     *  days before the sheet's today escalates it (once per claim ever); blank: off. Not dated. */
    public static final String ESCALATE_AFTER = "escalate-after";

    /** The maximum open claims: a whole number; opening a claim (alone, by the bulk button or a paste) is refused while
     *  its person already has that many OPEN or PENDING claims; blank: none. Not dated. */
    public static final String MAX_OPEN = "max-open";

    /** The review SLA: a whole number of days; a REVIEW claim whose review day plus this many days is before the
     *  sheet's today is review-late; blank: none. Not dated. */
    public static final String REVIEW_SLA = "review-sla";

    /** The pending SLA: a whole number of days; a PENDING claim whose pending day plus this many days is before the
     *  sheet's today is pending-late; blank: none. Not dated. */
    public static final String PENDING_SLA = "pending-sla";

    /** The score thresholds: whole numbers; while both are set each person shows a band (HIGH at or above the high
     *  threshold, MID at or above the mid one, else LOW); blank: no band. Not dated. */
    public static final String SCORE_MID = "score-mid";
    public static final String SCORE_HIGH = "score-high";

    /** The score log switch: {@code on} or blank (off); while on, changing the sheet's today writes a SCORE line per
     *  person (their score on the day being left) before the SNAPSHOT lines. Not dated. */
    public static final String SCORE_LOG = "score-log";

    /** The fiscal year start month: a month number 1 to 12; a fiscal year runs twelve months from the first day of
     *  that month, named FY&lt;yyyy&gt; by the calendar year its first day falls in. Never blank. Not dated. */
    public static final String FISCAL_START_MONTH = "fiscal-start-month";

    /** The fiscal year start month a sheet starts with. */
    public static final String DEFAULT_FISCAL_START_MONTH = "1";

    /** The entry date (YYYY-MM-DD): while set, the default date of a new claim (the claim form, the quick-add bar, a
     *  pasted line with a blank date, a correction) in place of the sheet's today; blank: off. Not dated. */
    public static final String ENTRY_DATE = "entry-date";

    /** The parent sheet: the id of a sheet (one that has been loaded) whose rates this sheet falls back on when a grade
     *  has no rate in force on a date on it — then the parent's parent, up to three levels up; blank: none. Not dated. */
    public static final String PARENT = "parent";

    /** The proof kinds: a comma separated list of proof kinds (receipt, photo); while set, a claim above the proof
     *  threshold needs at least one proof of each listed kind before it is settled or approved; blank: none. Not dated. */
    public static final String PROOF_KINDS = "proof-kinds";

    /** The default grade: one of the grades (A, B, C), the grade the quick-add bar gives a new person and an import
     *  line with a blank grade takes; blank: {@link #DEFAULT_DEFAULT_GRADE}. Changing it changes no one. Not dated. */
    public static final String DEFAULT_GRADE = "default-grade";

    /** The grade a blank default grade means. */
    public static final String DEFAULT_DEFAULT_GRADE = "A";

    /** Whether a key is dated (a setting that carries a figure: the clerk limit, the cap, the floor, the terms and each
     *  grade's, the late percent): its values are recorded from a from-date, in {@link DatedSetting}. The policy date,
     *  period numbering from and the entry date are not dated. */
    public static boolean isDated(String key) {
        return CLERK_LIMIT.equals(key) || CAP.equals(key) || PROOF_THRESHOLD.equals(key) || NOTE_THRESHOLD.equals(key) || REVIEW_THRESHOLD.equals(key) || FLOOR.equals(key) || TERMS.equals(key) || LATE_PCT.equals(key) || ROUNDING.equals(key)
                || isGradeTerms(key) || isGradeGrace(key) || isGradeProofThreshold(key) || isGradeClerkLimit(key);
    }

    /** Whether a key is one of the policy settings (the rounding mode, the floor, the cap, the terms, the late percent
     *  and the clerk limit — not a grade's own), versioned together: every change to one is a new {@link PolicyVersion}. */
    public static boolean isPolicy(String key) {
        return ROUNDING.equals(key) || FLOOR.equals(key) || CAP.equals(key) || TERMS.equals(key) || LATE_PCT.equals(key)
                || CLERK_LIMIT.equals(key);
    }

    /** The actions the permission matrix covers: a {@code perm-<action>} setting lists the roles that may take each. */
    public static final java.util.List<String> PERM_ACTIONS = java.util.List.of("open", "settle", "void", "reassign", "close", "reopen", "today");

    /** The permission setting of an action: a comma separated list of roles; blank: the standing rule. */
    public static String permOf(String action) {
        return "perm-" + action;
    }

    /** Whether a key is an action's permission setting. */
    public static boolean isPerm(String key) {
        return PERM_ACTIONS.stream().anyMatch(a -> permOf(a).equals(key));
    }

    /** The roles that may take an action when its permission setting is blank: reassign and reopen are a steward's;
     *  the others (changing the sheet's today among them: anyone but a viewer) a clerk's and a steward's. */
    public static java.util.Set<Role> standingRoles(String action) {
        return "reassign".equals(action) || "reopen".equals(action)
                ? java.util.EnumSet.of(Role.STEWARD) : java.util.EnumSet.of(Role.CLERK, Role.STEWARD);
    }

    /** The late percent a sheet starts with. */
    public static final String DEFAULT_LATE_PCT = "0.00";

    /** The terms a sheet starts with, in days. */
    public static final String DEFAULT_TERMS = "14";

    /** The floor a sheet starts with. */
    public static final String DEFAULT_FLOOR = "1.00";

    @Id
    @Column(name = "sheet_id")
    private String sheetId;

    @Id
    @Column(name = "setting_key")
    private String key;

    @Column(name = "setting_value")
    private String value;

    protected Setting() {}

    public Setting(String sheetId, String key, String value) {
        this.sheetId = sheetId;
        this.key = key;
        this.value = value;
    }

    public String getSheetId() { return sheetId; }
    public String getKey() { return key; }
    public String getValue() { return value; }

    public void setValue(String value) { this.value = value; }
}
