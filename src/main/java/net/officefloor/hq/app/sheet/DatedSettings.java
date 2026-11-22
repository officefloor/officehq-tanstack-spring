package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.person.Grade;

/**
 * A sheet's dated settings, able to say which value of a key is in force on a date: the one with the
 * latest from-date on or before it; before every from-date the sheet's starting value (floor 1.00,
 * late percent 0.00, terms 14 days; none for the clerk limit and the cap). A grade with no terms of
 * its own in force uses the sheet's terms.
 */
public final class DatedSettings {

    public static final String CLERK_LIMIT = "clerk-limit";
    public static final String FLOOR = "floor";
    public static final String TERMS = "terms";
    public static final String LATE_PCT = "late-pct";
    public static final String CAP = "cap";
    public static final String PROOF_THRESHOLD = "proof-threshold";
    public static final String NOTE_THRESHOLD = "note-threshold";
    public static final String ROUNDING = "rounding";
    public static final String REVIEW_THRESHOLD = "review-threshold";

    public static final BigDecimal START_FLOOR = new BigDecimal("1.00");
    public static final BigDecimal START_LATE_PCT = new BigDecimal("0.00");
    public static final int START_TERMS = 14;

    /** The key of a grade's own terms. */
    public static String termsKey(Grade grade) {
        return TERMS + "-" + grade.name();
    }

    /** The key of a grade's grace days. */
    public static String graceKey(Grade grade) {
        return "grace-" + grade.name();
    }

    /** The key of a grade's own clerk limit. */
    public static String clerkLimitKey(Grade grade) {
        return CLERK_LIMIT + "-" + grade.name();
    }

    /** The key of a grade's own proof threshold. */
    public static String proofThresholdKey(Grade grade) {
        return PROOF_THRESHOLD + "-" + grade.name();
    }

    /** A value in force: whether any is recorded on or before the date, and what it is (null: blank). */
    private record InForce(boolean recorded, String value) {
        static final InForce NONE = new InForce(false, null);
    }

    private final Map<String, List<DatedSetting>> byKey = new HashMap<>();

    DatedSettings(List<DatedSetting> byFrom) {
        for (DatedSetting s : byFrom) {
            byKey.computeIfAbsent(s.getKey(), k -> new ArrayList<>()).add(s);
        }
    }

    private InForce on(String key, LocalDate date) {
        InForce applies = InForce.NONE;
        for (DatedSetting s : byKey.getOrDefault(key, List.of())) {
            if (!s.getFrom().isAfter(date)) {
                applies = new InForce(true, s.getValue());
            }
        }
        return applies;
    }

    private static BigDecimal money(String v) {
        return v == null || v.isEmpty() ? null : new BigDecimal(v).setScale(2);
    }

    /** The clerk limit in force on the date; null when there is none. */
    public BigDecimal clerkLimitOn(LocalDate date) {
        return money(on(CLERK_LIMIT, date).value());
    }

    /** The grade's own clerk limit in force on the date; null when none (blank or never recorded). */
    public BigDecimal gradeClerkLimitOn(Grade grade, LocalDate date) {
        return grade == null ? null : money(on(clerkLimitKey(grade), date).value());
    }

    /** The clerk limit in force on the date for a claim of the grade: the grade's own when one is
     *  in force, else the sheet's; null when there is none. */
    public BigDecimal clerkLimitOn(Grade grade, LocalDate date) {
        BigDecimal own = gradeClerkLimitOn(grade, date);
        return own != null ? own : clerkLimitOn(date);
    }

    /** The cap in force on the date; null when there is none. */
    public BigDecimal capOn(LocalDate date) {
        return money(on(CAP, date).value());
    }

    /** The proof threshold in force on the date; null when there is none. */
    public BigDecimal proofThresholdOn(LocalDate date) {
        return money(on(PROOF_THRESHOLD, date).value());
    }

    /** The grade's own proof threshold in force on the date; null when none (blank or never recorded). */
    public BigDecimal gradeProofThresholdOn(Grade grade, LocalDate date) {
        return grade == null ? null : money(on(proofThresholdKey(grade), date).value());
    }

    /** The proof threshold in force on the date for a claim of the grade: the grade's own when one
     *  is in force, else the sheet's; null when there is none. */
    public BigDecimal proofThresholdOn(Grade grade, LocalDate date) {
        BigDecimal own = gradeProofThresholdOn(grade, date);
        return own != null ? own : proofThresholdOn(date);
    }

    /** The note threshold in force on the date; null when there is none. */
    public BigDecimal noteThresholdOn(LocalDate date) {
        return money(on(NOTE_THRESHOLD, date).value());
    }

    /** The review threshold in force on the date; null when there is none. */
    public BigDecimal reviewThresholdOn(LocalDate date) {
        return money(on(REVIEW_THRESHOLD, date).value());
    }

    /** The rounding mode in force on the date (half-up or half-even); null when none (blank or never recorded). */
    public String roundingOn(LocalDate date) {
        String v = on(ROUNDING, date).value();
        return v == null || v.isEmpty() ? null : v;
    }

    /** The floor in force on the date. */
    public BigDecimal floorOn(LocalDate date) {
        InForce f = on(FLOOR, date);
        return f.recorded() && f.value() != null ? money(f.value()) : START_FLOOR;
    }

    /** The late percent in force on the date. */
    public BigDecimal latePctOn(LocalDate date) {
        InForce f = on(LATE_PCT, date);
        return f.recorded() && f.value() != null ? money(f.value()) : START_LATE_PCT;
    }

    /** The sheet's terms in force on the date. */
    public int termsOn(LocalDate date) {
        InForce f = on(TERMS, date);
        return f.recorded() && f.value() != null ? Integer.parseInt(f.value()) : START_TERMS;
    }

    /** The grade's terms in force on the date: its own when one is in force, else the sheet's. */
    public int termsOn(Grade grade, LocalDate date) {
        if (grade != null) {
            InForce f = on(termsKey(grade), date);
            if (f.recorded() && f.value() != null) {
                return Integer.parseInt(f.value());
            }
        }
        return termsOn(date);
    }

    /** The grade's grace days in force on the date; null when none (blank or never recorded). */
    public Integer graceOn(Grade grade, LocalDate date) {
        if (grade == null) {
            return null;
        }
        InForce f = on(graceKey(grade), date);
        return f.recorded() && f.value() != null && !f.value().isEmpty() ? Integer.valueOf(f.value()) : null;
    }

    /**
     * The date a claim's lateness counts from: its due-by plus the grace days of the grade (the
     * person's grade in force on the claim's date) in force on the claim's date, if any. The claim
     * is overdue once this is before today, and its late charge's 30-day boundaries count from it.
     */
    public LocalDate lateFrom(Grade grade, LocalDate claimDate, LocalDate dueBy) {
        Integer grace = graceOn(grade, claimDate);
        return grace == null ? dueBy : dueBy.plusDays(grace);
    }
}
