package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The sheet's dated settings: each figure setting (the clerk limit, the floor, the late percent,
 * the terms, the sheet's and each grade's, the cap) is recorded from a from-date. The value in
 * force on a date is the one with the latest from-date on or before it; before every from-date the
 * sheet's starting value (floor 1.00, late percent 0.00, terms 14 days), or none for a key without
 * one. A claim's floor, late percent, terms and clerk limit are those in force on its date; a
 * person's cap the one in force on the date of their latest claim that counts.
 *
 * The policy settings (the rounding mode, the floor, the cap, the terms, the late percent and the
 * clerk limit, the sheet's own) are versioned together: every change to one of them is a new policy
 * version, numbered from 1 in the order made, from the from-date it was recorded from.
 */
@Component
public class SheetSettings {

    public static final String CLERK_LIMIT = "clerk-limit";
    public static final String FLOOR = "floor";
    public static final String TERMS = "terms";
    public static final String LATE_PCT = "late-pct";
    public static final String CAP = "cap";
    public static final String PROOF_THRESHOLD = "proof-threshold";
    public static final String NOTE_THRESHOLD = "note-threshold";
    /** The rounding mode, dated like the floor: half-up or half-even (blank: none, the policy date rounds). */
    public static final String ROUNDING = "rounding";

    /** The review threshold, dated like the floor: a claim whose due is above it goes to REVIEW when opened (blank: none). */
    public static final String REVIEW_THRESHOLD = "review-threshold";

    /** The sheet's grace days: a whole number of days (blank: off); not dated. */
    public static final String GRACE_DAYS = "grace-days";

    /** The sheet's escalation gap: a whole number of days (blank: off); not dated. */
    public static final String ESCALATE_AFTER = "escalate-after";

    /** The sheet's review SLA: a whole number of days (blank: none); not dated. A REVIEW claim whose
     *  review day plus it is before the sheet's today is review-late. */
    public static final String REVIEW_SLA = "review-sla";

    /** The sheet's pending SLA: a whole number of days (blank: none); not dated. A PENDING claim whose
     *  pending day plus it is before the sheet's today is pending-late. */
    public static final String PENDING_SLA = "pending-sla";

    /** The sheet's maximum of open claims per person: a whole number (blank: none); not dated.
     *  Opening a claim is refused when its person already has that many OPEN or PENDING claims. */
    public static final String MAX_OPEN = "max-open";

    /** The sheet's mid score threshold: a whole number (blank: none); not dated. */
    public static final String SCORE_MID = "score-mid";

    /** The sheet's high score threshold: a whole number (blank: none); not dated. While both are
     *  set, each person shows a band: HIGH at or above the high one, MID at or above the mid one, else LOW. */
    public static final String SCORE_HIGH = "score-high";

    /** The sheet's score log switch: on or blank (off); not dated. While on, changing the sheet's
     *  today writes one SCORE line per person, with their score on the day being left. */
    public static final String SCORE_LOG = "score-log";

    /** The sheet's proof kinds: a comma separated list of proof kinds (receipt, photo) (blank:
     *  none); not dated. While set, a claim above the proof threshold needs a proof of each. */
    public static final String PROOF_KINDS = "proof-kinds";

    /** The sheet's alert threshold: 0.00 or more with two decimals (blank: off); not dated. */
    public static final String ALERT_THRESHOLD = "alert-threshold";

    /** The sheet's fiscal year start month: 1 to 12 (1 unless set); not dated. */
    public static final String FISCAL_START_MONTH = "fiscal-start-month";

    /** The sheet's default grade: A, B or C (blank: A); not dated. A person the quick-add bar adds,
     *  or an import line with a blank grade, takes it. */
    public static final String DEFAULT_GRADE = "default-grade";

    /** The prefix of the permission matrix keys: perm-open, perm-settle, ... (not dated). */
    public static final String PERM = "perm-";
    /** The from-date an undated setting is recorded from: it holds on every date. */
    public static final LocalDate UNDATED = LocalDate.of(1, 1, 1);

    public static final BigDecimal START_FLOOR = new BigDecimal("1.00");
    public static final BigDecimal START_LATE_PCT = new BigDecimal("0.00");
    public static final int START_TERMS = 14;

    private final SheetSettingRepository settings;
    private final SettingChangeRepository changes;
    private final SheetRepository sheets;

    public SheetSettings(SheetSettingRepository settings, SettingChangeRepository changes, SheetRepository sheets) {
        this.settings = settings;
        this.changes = changes;
        this.sheets = sheets;
    }

    /** The key of a grade's own terms (A, B or C). */
    public static String gradeTermsKey(String grade) {
        return TERMS + "-" + grade;
    }

    /** The key of a grade's clerk limit (A, B or C): clerk-limit-A, -B, -C. */
    public static String gradeClerkLimitKey(String grade) {
        return CLERK_LIMIT + "-" + grade;
    }

    /** The key of a grade's proof threshold (A, B or C): proof-threshold-A, -B, -C. */
    public static String gradeProofThresholdKey(String grade) {
        return PROOF_THRESHOLD + "-" + grade;
    }

    /** The key of a grade's grace days (A, B or C): grace-A, grace-B, grace-C. */
    public static String gradeGraceKey(String grade) {
        return "grace-" + grade;
    }

    /**
     * Records the value from the date, keeping the values recorded from other dates; one already
     * recorded from that date is replaced. A null value is a blank one.
     */
    public void record(String sheetId, String key, LocalDate from, String value) {
        SheetSetting row = settings.findBySheetIdAndKeyAndFrom(sheetId, key, from)
                .orElseGet(() -> new SheetSetting(sheetId, key, from, value));
        row.setValue(value);
        settings.saveAndFlush(row);
        // kept with the sheet's today, so the settings as they stood on an earlier date can be worked out
        changes.saveAndFlush(new SettingChange(sheetId, key, from, value,
                sheets.findById(sheetId).map(Sheet::getToday).orElse(null)));
    }

    /** The keys of the policy settings: a change to any of them is a new policy version. */
    public static final java.util.Set<String> POLICY_KEYS = java.util.Set.of(ROUNDING, FLOOR, CAP, TERMS, LATE_PCT, CLERK_LIMIT);

    /** The from-date of each policy version, in the order made (version n is the n-th). */
    public List<LocalDate> policyVersions(String sheetId) {
        return changes.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(c -> POLICY_KEYS.contains(c.getKey()))
                .map(SettingChange::getFrom)
                .toList();
    }

    /** Each policy version, in the order made (version n is the n-th): the change that made it. */
    public List<SettingChange> policyChanges(String sheetId) {
        return changes.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(c -> POLICY_KEYS.contains(c.getKey()))
                .toList();
    }

    /** The policy version in force on the date: how many versions are from a date on or before it. */
    public static int policyVersionOn(List<LocalDate> versions, LocalDate date) {
        if (date == null) {
            return 0;
        }
        return (int) versions.stream().filter(from -> from == null || !from.isAfter(date)).count();
    }

    /**
     * The settings as they stood at the end of {@code day}: of the records made by then, the last
     * for each key and from-date.
     */
    public List<SheetSetting> recordedBy(String sheetId, LocalDate day) {
        java.util.Map<String, SheetSetting> standing = new java.util.LinkedHashMap<>();
        for (SettingChange c : changes.findBySheetIdOrderByIdAsc(sheetId)) {
            if (c.madeBy(day)) {
                standing.put(c.getKey() + "|" + c.getFrom(), new SheetSetting(sheetId, c.getKey(), c.getFrom(), c.getValue()));
            }
        }
        return List.copyOf(standing.values());
    }

    /** The value of the key in force on the date among {@code recorded}; null when none is (or blank). */
    public static String valueOn(List<SheetSetting> recorded, String key, LocalDate date) {
        return recordOn(recorded, key, date).map(SheetSetting::getValue).orElse(null);
    }

    /** The floor in force on the date among {@code recorded}. */
    public static BigDecimal floorOn(List<SheetSetting> recorded, LocalDate date) {
        String value = valueOn(recorded, FLOOR, date);
        return value == null ? START_FLOOR : new BigDecimal(value).setScale(2);
    }

    /** The late percent in force on the date among {@code recorded}. */
    public static BigDecimal latePctOn(List<SheetSetting> recorded, LocalDate date) {
        String value = valueOn(recorded, LATE_PCT, date);
        return value == null ? START_LATE_PCT : new BigDecimal(value).setScale(2);
    }

    /** The grade's grace days in force on the date among {@code recorded}; 0 when none (or blank). */
    public static int gradeGraceOn(List<SheetSetting> recorded, String grade, LocalDate date) {
        String value = grade == null ? null : valueOn(recorded, gradeGraceKey(grade), date);
        return value == null || value.isBlank() ? 0 : Integer.parseInt(value.strip());
    }

    /** The cap in force on the date among {@code recorded}; null for none. */
    public static BigDecimal capOn(List<SheetSetting> recorded, LocalDate date) {
        String value = valueOn(recorded, CAP, date);
        return value == null ? null : new BigDecimal(value).setScale(2);
    }

    /** Records the undated setting's value (null: blank), replacing the one recorded before. */
    public void recordUndated(String sheetId, String key, String value) {
        record(sheetId, key, UNDATED, value);
    }

    /** The undated setting's value; null when none is recorded (or it is blank). */
    public String undatedValue(String sheetId, String key) {
        return settings.findBySheetIdAndKeyAndFrom(sheetId, key, UNDATED).map(SheetSetting::getValue).orElse(null);
    }

    /** The sheet's grace days; null when blank (off). */
    public Integer graceDays(String sheetId) {
        String value = undatedValue(sheetId, GRACE_DAYS);
        return value == null || value.isBlank() ? null : Integer.valueOf(value);
    }

    /** The sheet's escalation gap in days; null when blank (off). */
    public Integer escalateAfter(String sheetId) {
        String value = undatedValue(sheetId, ESCALATE_AFTER);
        return value == null || value.isBlank() ? null : Integer.valueOf(value.strip());
    }

    /** The sheet's review SLA in days; null when blank (none). */
    public Integer reviewSla(String sheetId) {
        String value = undatedValue(sheetId, REVIEW_SLA);
        return value == null || value.isBlank() ? null : Integer.valueOf(value.strip());
    }

    /** The sheet's pending SLA in days; null when blank (none). */
    public Integer pendingSla(String sheetId) {
        return wholeUndated(sheetId, PENDING_SLA);
    }

    /** The sheet's maximum of open claims per person; null when blank (none). */
    public Integer maxOpen(String sheetId) {
        return wholeUndated(sheetId, MAX_OPEN);
    }

    /** The sheet's mid score threshold; null when blank (none). */
    public Integer scoreMid(String sheetId) {
        return wholeUndated(sheetId, SCORE_MID);
    }

    /** The sheet's high score threshold; null when blank (none). */
    public Integer scoreHigh(String sheetId) {
        return wholeUndated(sheetId, SCORE_HIGH);
    }

    /** Whether the sheet's score log is on. */
    public boolean scoreLog(String sheetId) {
        String value = undatedValue(sheetId, SCORE_LOG);
        return value != null && value.strip().equals("on");
    }

    private Integer wholeUndated(String sheetId, String key) {
        String value = undatedValue(sheetId, key);
        return value == null || value.isBlank() ? null : Integer.valueOf(value.strip());
    }

    /** The sheet's proof kinds (kept on the sheet), as listed; empty when blank (none). */
    public List<String> proofKinds(String sheetId) {
        String value = sheets.findById(sheetId).map(Sheet::getProofKinds).orElse(null);
        return value == null || value.isBlank() ? List.of() : List.of(value.strip().split("\\s*,\\s*"));
    }

    /** The sheet's alert threshold; null when blank (off). */
    public BigDecimal alertThreshold(String sheetId) {
        String value = undatedValue(sheetId, ALERT_THRESHOLD);
        return value == null || value.isBlank() ? null : new BigDecimal(value.strip()).setScale(2);
    }

    /** The sheet's default grade as set; null when blank. */
    public String defaultGradeSet(String sheetId) {
        String value = undatedValue(sheetId, DEFAULT_GRADE);
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** The grade a new person takes when none is given: the sheet's default grade, A when blank. */
    public String defaultGrade(String sheetId) {
        String value = defaultGradeSet(sheetId);
        return value == null ? "A" : value;
    }

    /** The sheet's fiscal year start month, 1 to 12; 1 unless set. */
    public int fiscalStartMonth(String sheetId) {
        String value = undatedValue(sheetId, FISCAL_START_MONTH);
        return value == null || value.isBlank() ? 1 : Integer.parseInt(value.strip());
    }

    /** The calendar year of the first day of the fiscal year (starting in {@code startMonth}) the date falls in. */
    public static int fiscalYearOf(LocalDate date, int startMonth) {
        return date.getMonthValue() >= startMonth ? date.getYear() : date.getYear() - 1;
    }

    /** Every value recorded on the sheet, by key, then from-date. */
    public List<SheetSetting> recorded(String sheetId) {
        return settings.findBySheetId(sheetId).stream()
                .sorted(Comparator.comparing(SheetSetting::getKey).thenComparing(SheetSetting::getFrom))
                .toList();
    }

    /** The record of the key in force on the date, if any is (its value may be blank: null). */
    public Optional<SheetSetting> recordOn(String sheetId, String key, LocalDate date) {
        return recordOn(settings.findBySheetId(sheetId), key, date);
    }

    private static Optional<SheetSetting> recordOn(List<SheetSetting> all, String key, LocalDate date) {
        if (date == null) {
            return Optional.empty();
        }
        return all.stream()
                .filter(s -> s.getKey().equals(key) && !s.getFrom().isAfter(date))
                .max(Comparator.comparing(SheetSetting::getFrom));
    }

    /** The value of the key in force on the date; null when none is (or it is blank). */
    public String valueOn(String sheetId, String key, LocalDate date) {
        return recordOn(sheetId, key, date).map(SheetSetting::getValue).orElse(null);
    }

    private BigDecimal moneyOn(String sheetId, String key, LocalDate date) {
        String value = valueOn(sheetId, key, date);
        return value == null ? null : new BigDecimal(value).setScale(2);
    }

    /** The floor in force on the date: no live due of a claim dated then is below it. */
    public BigDecimal floorOn(String sheetId, LocalDate date) {
        BigDecimal value = moneyOn(sheetId, FLOOR, date);
        return value == null ? START_FLOOR : value;
    }

    /** The late percent in force on the date. */
    public BigDecimal latePctOn(String sheetId, LocalDate date) {
        BigDecimal value = moneyOn(sheetId, LATE_PCT, date);
        return value == null ? START_LATE_PCT : value;
    }

    /** The sheet's terms in force on the date. */
    public int termsOn(String sheetId, LocalDate date) {
        String value = valueOn(sheetId, TERMS, date);
        return value == null ? START_TERMS : Integer.parseInt(value);
    }

    /** The grade's own terms in force on the date; null when it has none then (the sheet's terms). */
    public Integer gradeTermsOn(String sheetId, String grade, LocalDate date) {
        String value = valueOn(sheetId, gradeTermsKey(grade), date);
        return value == null ? null : Integer.valueOf(value);
    }

    /** The grade's grace days in force on the date; null when it has none then (or blank). */
    public Integer gradeGraceOn(String sheetId, String grade, LocalDate date) {
        String value = grade == null ? null : valueOn(sheetId, gradeGraceKey(grade), date);
        return value == null || value.isBlank() ? null : Integer.valueOf(value.strip());
    }

    /** The terms in force for the grade on the date: its own, else the sheet's. */
    public int termsFor(String sheetId, String grade, LocalDate date) {
        Integer own = grade == null ? null : gradeTermsOn(sheetId, grade, date);
        return own == null ? termsOn(sheetId, date) : own;
    }

    /** The clerk limit in force on the date; null for no limit. */
    public BigDecimal clerkLimitOn(String sheetId, LocalDate date) {
        return moneyOn(sheetId, CLERK_LIMIT, date);
    }

    /** The grade's own clerk limit in force on the date; null when it has none then (or blank). */
    public BigDecimal gradeClerkLimitOn(String sheetId, String grade, LocalDate date) {
        String value = grade == null ? null : valueOn(sheetId, gradeClerkLimitKey(grade), date);
        return value == null || value.isBlank() ? null : new BigDecimal(value.strip()).setScale(2);
    }

    /**
     * The clerk limit in force for the grade on the date: the grade's own when one is set then,
     * else the sheet's; null for no limit.
     */
    public BigDecimal clerkLimitFor(String sheetId, String grade, LocalDate date) {
        BigDecimal own = gradeClerkLimitOn(sheetId, grade, date);
        return own != null ? own : clerkLimitOn(sheetId, date);
    }

    /** The proof threshold in force on the date; null for none. */
    public BigDecimal proofThresholdOn(String sheetId, LocalDate date) {
        return moneyOn(sheetId, PROOF_THRESHOLD, date);
    }

    /** The grade's own proof threshold in force on the date; null when it has none then (or blank). */
    public BigDecimal gradeProofThresholdOn(String sheetId, String grade, LocalDate date) {
        String value = grade == null ? null : valueOn(sheetId, gradeProofThresholdKey(grade), date);
        return value == null || value.isBlank() ? null : new BigDecimal(value.strip()).setScale(2);
    }

    /**
     * The proof threshold in force for the grade on the date: the grade's own when one is set then,
     * else the sheet's; null for none.
     */
    public BigDecimal proofThresholdFor(String sheetId, String grade, LocalDate date) {
        BigDecimal own = gradeProofThresholdOn(sheetId, grade, date);
        return own != null ? own : proofThresholdOn(sheetId, date);
    }

    /** The review threshold in force on the date; null for none (or blank). */
    public BigDecimal reviewThresholdOn(String sheetId, LocalDate date) {
        String value = valueOn(sheetId, REVIEW_THRESHOLD, date);
        return value == null || value.isBlank() ? null : new BigDecimal(value.strip()).setScale(2);
    }

    /** The note threshold in force on the date; null for none. */
    public BigDecimal noteThresholdOn(String sheetId, LocalDate date) {
        return moneyOn(sheetId, NOTE_THRESHOLD, date);
    }

    /** The rounding mode in force on the date; null when none is (or it is blank). */
    public java.math.RoundingMode roundingOn(String sheetId, LocalDate date) {
        return roundingMode(valueOn(sheetId, ROUNDING, date));
    }

    /** The rounding mode a value names: half-up or half-even; null for anything else (blank). */
    public static java.math.RoundingMode roundingMode(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.strip()) {
            case "half-up" -> java.math.RoundingMode.HALF_UP;
            case "half-even" -> java.math.RoundingMode.HALF_EVEN;
            default -> null;
        };
    }

    /** The cap in force on the date; null for no cap. */
    public BigDecimal capOn(String sheetId, LocalDate date) {
        return moneyOn(sheetId, CAP, date);
    }
}
