package net.officefloor.hq.app.access;

import java.util.List;
import java.util.Map;

/**
 * The sheet's settings as the screen sees them: the clerk limit (two decimals), null for none; the
 * floor (two decimals); the terms (whole days); the late percent (two decimals); the
 * policy date (yyyy-MM-dd), null when blank (the sheet's today); the period numbering from-date
 * (yyyy-MM-dd), null when blank (off); the terms of grade A, B and C (whole days), null when the
 * grade has none of its own (then the sheet's terms); the cap (two decimals), null for none; the
 * proof threshold (two decimals), null for none; the note threshold (two decimals, the last
 * component), null for none; the grace days (whole days,
 * not dated), null when blank (off). Each is
 * the value in force on the sheet's today. {@code recorded} is every dated value recorded, by key
 * and from-date (oldest first), so the screen can tell the value in force on a claim's date.
 * {@code perms} is the permission matrix as entered, by action (open, settle, void, reassign,
 * close, reopen): the roles that may take it, "" when blank (the standing rule). {@code entryDate}
 * is the entry date (yyyy-MM-dd, not dated), null when blank (off: a new claim defaults to the sheet's today).
 * {@code graceA}, {@code graceB}, {@code graceC} are each grade's grace days in force on the sheet's
 * today (whole days), null when none. {@code proofThresholdA}, {@code proofThresholdB},
 * {@code proofThresholdC} are each grade's own proof threshold in force on the sheet's today (two
 * decimals), null when none (the sheet's applies). {@code pot} is the pot (two decimals, not dated),
 * null when blank (none). {@code parent} is the parent sheet's id (not dated), null when none.
 * {@code fiscalStartMonth} is the fiscal year start month (1 to 12, not dated; 1 unless set).
 * {@code alertThreshold} is the alert threshold (two decimals, not dated), null when blank (off).
 * {@code escalateAfter} is the escalation gap (whole days, not dated), null when blank (off).
 * {@code reviewSla} is the review SLA (whole days, not dated), null when blank (none).
 * {@code pendingSla} is the pending SLA (whole days, not dated), null when blank (none).
 * {@code rounding} is the rounding mode in force on the sheet's today (half-up or half-even), null when none.
 * {@code reviewThreshold} is the review threshold in force on the sheet's today (two decimals), null when none.
 * {@code defaultGrade} is the default grade (A, B or C, not dated), null when blank (A).
 * {@code clerkLimitA}, {@code clerkLimitB}, {@code clerkLimitC} are each grade's own clerk limit in
 * force on the sheet's today (two decimals), null when none (the sheet's applies).
 * {@code scoreMid}, {@code scoreHigh} are the score thresholds (whole numbers, not dated), null when blank.
 * {@code scoreLog} is the score log switch (not dated): "on", null when blank (off).
 * {@code maxOpen} is the maximum of open claims per person (whole number, not dated), null when blank (none).
 * {@code proofKinds} is the proof kinds (a comma separated list, not dated), null when blank (none).
 * {@code policyVersions} is the from-date (yyyy-MM-dd) of each policy version, in the order made:
 * the current policy version is how many there are, and a claim's the number of them from a date on
 * or before its date.
 * {@code policyChanges} is, for each policy version in the same order, the setting change that made
 * it: its key, from-date (yyyy-MM-dd) and value (null: blank).
 */
public record SettingsView(String clerkLimit, String floor, int terms, String latePct, String policyDate,
        String periodNumberingFrom, Integer termsA, Integer termsB, Integer termsC, String cap,
        String proofThreshold, Integer graceDays, List<Recorded> recorded, Map<String, String> perms,
        String noteThreshold, String entryDate, Integer graceA, Integer graceB, Integer graceC,
        String proofThresholdA, String proofThresholdB, String proofThresholdC, String pot, String parent,
        int fiscalStartMonth, String alertThreshold, String rounding, String reviewThreshold,
        Integer escalateAfter, Integer reviewSla, String proofKinds,
        String defaultGrade, String clerkLimitA, String clerkLimitB, String clerkLimitC,
        Integer scoreMid, Integer scoreHigh, String scoreLog, Integer maxOpen, Integer pendingSla,
        List<String> policyVersions, List<Recorded> policyChanges) {

    /** One recorded value of a dated setting: its key, from-date (yyyy-MM-dd) and value (null: blank). */
    public record Recorded(String key, String from, String value) {
    }
}
