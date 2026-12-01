package net.officefloor.hq.app.setting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's dated settings: each value is recorded from a from-date, and the value in force on a
 * date is the one with the latest from-date on or before it. Before every from-date a setting has
 * its starting value (the floor 1.00, the late percent 0.00, the terms 14 days); the clerk limit,
 * the cap and a grade's own terms have none.
 */
@Service
public class DatedSettings {

    public static final String FLOOR = "floor";
    public static final String LATE_PCT = "late-pct";
    public static final String TERMS = "terms";
    public static final String CLERK_LIMIT = "clerk-limit";
    public static final String CAP = "cap";
    public static final String PROOF_THRESHOLD = "proof-threshold";
    public static final String NOTE_THRESHOLD = "note-threshold";
    public static final String ROUNDING = "rounding";
    public static final String REVIEW_THRESHOLD = "review-threshold";
    public static final String HALF_UP = "half-up";
    public static final String HALF_EVEN = "half-even";

    public static final BigDecimal START_FLOOR = new BigDecimal("1.00");
    public static final BigDecimal START_LATE_PCT = new BigDecimal("0.00");
    public static final int START_TERMS = 14;

    /** The key of a grade's own terms. */
    public static String gradeTerms(String grade) {
        return TERMS + "-" + grade;
    }

    /** The key of a grade's grace days. */
    public static String gradeGrace(String grade) {
        return "grace-" + grade;
    }

    /** A value found in force: its text, null when blank. */
    public record Value(String text) {
    }

    /** The policy settings: versioned together, every change to one of them a new policy version. */
    public static final java.util.Set<String> POLICY = java.util.Set.of(ROUNDING, FLOOR, CAP, TERMS, LATE_PCT,
            CLERK_LIMIT);

    private final DatedSettingRepository repository;
    private final PolicyVersionRepository versions;

    public DatedSettings(DatedSettingRepository repository, PolicyVersionRepository versions) {
        this.repository = repository;
        this.versions = versions;
    }

    /** The sheet's current policy version: how many have been made (0 when none). */
    @Transactional(readOnly = true)
    public int policyVersion(String sheetId) {
        return (int) versions.countBySheetId(sheetId);
    }

    /** The sheet's policy versions, in the order made. */
    @Transactional(readOnly = true)
    public java.util.List<PolicyVersion> policyVersions(String sheetId) {
        return versions.findBySheetIdOrderByNumberAsc(sheetId);
    }

    /** The value recorded in force on the date; empty when the date is before every from-date. */
    @Transactional(readOnly = true)
    public Optional<Value> on(String sheetId, String key, LocalDate date) {
        return repository.findBySheetIdAndKeyOrderByFromDesc(sheetId, key).stream()
                .filter(s -> !s.getFrom().isAfter(date)).findFirst().map(s -> new Value(s.getValue()));
    }

    /** Record the value (null: blank) from the date, replacing one already recorded from it. */
    @Transactional
    public void record(String sheetId, String key, LocalDate from, String value) {
        DatedSetting s = repository.findById(new DatedSetting.Key(sheetId, key, from))
                .orElseGet(() -> new DatedSetting(sheetId, key, from, value));
        s.setValue(value);
        repository.saveAndFlush(s);
        if (POLICY.contains(key)) {
            int number = policyVersion(sheetId) + 1;
            versions.saveAndFlush(new PolicyVersion(sheetId, number, key, from, value));
        }
    }

    public BigDecimal floor(String sheetId, LocalDate date) {
        return decimal(sheetId, FLOOR, date).orElse(START_FLOOR);
    }

    /** A setting's value from a date (text, null when blank). */
    public record Step(LocalDate from, String value) {
    }

    /** The setting's recorded values on the sheet, earliest from-date first. */
    @Transactional(readOnly = true)
    public java.util.List<Step> history(String sheetId, String key) {
        java.util.List<Step> steps = new java.util.ArrayList<>(repository
                .findBySheetIdAndKeyOrderByFromDesc(sheetId, key).stream()
                .map(s -> new Step(s.getFrom(), s.getValue())).toList());
        java.util.Collections.reverse(steps);
        return steps;
    }

    public BigDecimal latePct(String sheetId, LocalDate date) {
        return decimal(sheetId, LATE_PCT, date).orElse(START_LATE_PCT);
    }

    public int terms(String sheetId, LocalDate date) {
        return on(sheetId, TERMS, date).map(Value::text).map(Integer::valueOf).orElse(START_TERMS);
    }

    /** A grade's own terms on the date; null when it has none then (it uses the sheet's terms). */
    public Integer gradeTerms(String sheetId, String grade, LocalDate date) {
        return on(sheetId, gradeTerms(grade), date).map(Value::text).map(Integer::valueOf).orElse(null);
    }

    /** The terms in force on the date for a grade: its own when set then, else the sheet's. */
    public int termsFor(String sheetId, String grade, LocalDate date) {
        Integer own = grade == null ? null : gradeTerms(sheetId, grade, date);
        return own != null ? own : terms(sheetId, date);
    }

    /** A grade's grace days on the date; null when it has none then (blank, or before any). */
    public Integer gradeGrace(String sheetId, String grade, LocalDate date) {
        if (grade == null) {
            return null;
        }
        return on(sheetId, gradeGrace(grade), date).map(Value::text).map(Integer::valueOf).orElse(null);
    }

    /** The clerk limit on the date; null for no limit. */
    public BigDecimal clerkLimit(String sheetId, LocalDate date) {
        return decimal(sheetId, CLERK_LIMIT, date).orElse(null);
    }

    /** The key of a grade's own clerk limit. */
    public static String gradeClerkLimit(String grade) {
        return CLERK_LIMIT + "-" + grade;
    }

    /** A grade's own clerk limit on the date; null when it has none then (blank, or before any). */
    public BigDecimal gradeClerkLimit(String sheetId, String grade, LocalDate date) {
        return grade == null ? null : decimal(sheetId, gradeClerkLimit(grade), date).orElse(null);
    }

    /** The clerk limit in force on the date for a grade: its own when set then, else the sheet's. */
    public BigDecimal clerkLimitFor(String sheetId, String grade, LocalDate date) {
        BigDecimal own = gradeClerkLimit(sheetId, grade, date);
        return own != null ? own : clerkLimit(sheetId, date);
    }

    /** The cap on the date; null for none. */
    public BigDecimal cap(String sheetId, LocalDate date) {
        return decimal(sheetId, CAP, date).orElse(null);
    }

    /** The proof threshold on the date; null for none. */
    public BigDecimal proofThreshold(String sheetId, LocalDate date) {
        return decimal(sheetId, PROOF_THRESHOLD, date).orElse(null);
    }

    /** The key of a grade's own proof threshold. */
    public static String gradeProofThreshold(String grade) {
        return PROOF_THRESHOLD + "-" + grade;
    }

    /** A grade's own proof threshold on the date; null when it has none then (blank, or before any). */
    public BigDecimal gradeProofThreshold(String sheetId, String grade, LocalDate date) {
        return grade == null ? null : decimal(sheetId, gradeProofThreshold(grade), date).orElse(null);
    }

    /** The proof threshold in force on the date for a grade: its own when set then, else the sheet's. */
    public BigDecimal proofThresholdFor(String sheetId, String grade, LocalDate date) {
        BigDecimal own = gradeProofThreshold(sheetId, grade, date);
        return own != null ? own : proofThreshold(sheetId, date);
    }

    /** The note threshold on the date; null for none. */
    public BigDecimal noteThreshold(String sheetId, LocalDate date) {
        return decimal(sheetId, NOTE_THRESHOLD, date).orElse(null);
    }

    /** The review threshold on the date; null for none. */
    public BigDecimal reviewThreshold(String sheetId, LocalDate date) {
        return decimal(sheetId, REVIEW_THRESHOLD, date).orElse(null);
    }

    /** The rounding mode (half-up or half-even) on the date; null for none (blank, or before any). */
    public String rounding(String sheetId, LocalDate date) {
        return on(sheetId, ROUNDING, date).map(Value::text).orElse(null);
    }

    /** The rounding mode in force on the date as a {@link java.math.RoundingMode}; null for none. */
    public java.math.RoundingMode roundingMode(String sheetId, LocalDate date) {
        String mode = rounding(sheetId, date);
        if (HALF_UP.equals(mode)) {
            return java.math.RoundingMode.HALF_UP;
        }
        if (HALF_EVEN.equals(mode)) {
            return java.math.RoundingMode.HALF_EVEN;
        }
        return null;
    }

    private Optional<BigDecimal> decimal(String sheetId, String key, LocalDate date) {
        return on(sheetId, key, date).map(Value::text).map(t -> new BigDecimal(t).setScale(2));
    }
}
