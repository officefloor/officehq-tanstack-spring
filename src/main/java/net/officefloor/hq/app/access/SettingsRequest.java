package net.officefloor.hq.app.access;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The settings form: each setting given is saved, one left out (null) is unchanged. The clerk
 * limit is 0.00 or more with up to two decimals (blank: no limit); the floor is 0.00 or more with
 * up to two decimals and may not be blank; the terms are a whole number of days, 0 or more, and may
 * not be blank; the late percent is 0.00 or more with up to two decimals and may not be blank; the policy date is a yyyy-MM-dd date (blank: the sheet's today); the period numbering from-date is a
 * yyyy-MM-dd date (blank: off); the terms of grade A, B or C are a whole number of days, 0 or more
 * (blank: the grade uses the sheet's terms); the cap is 0.00 or more with up to two decimals (blank: none).
 * The entry date is a yyyy-MM-dd date (blank: off; not dated): while set, the default date of a new claim.
 * The grace days are a whole number of days, 0 or more (blank: off; not dated).
 * Each grade's grace days (grace-A, grace-B, grace-C) are a whole number of days, 0 or more (blank:
 * none), dated like the floor: each has a from-date (blank: the sheet's today).
 * Each grade's proof threshold (proof-threshold-A, -B, -C) is 0.00 or more with up to two decimals
 * (blank: none, the sheet's proof threshold applies), dated like the floor.
 * Each grade's clerk limit (clerk-limit-A, -B, -C) is 0.00 or more with up to two decimals
 * (blank: none, the sheet's clerk limit applies), dated like the floor.
 * The parent is the id of a sheet that has been loaded (blank: none; not dated): not this sheet,
 * nor one that has this sheet as an ancestor.
 * The escalation gap is a whole number of days, 0 or more (blank: off; not dated).
 * The review SLA is a whole number of days, 0 or more (blank: none; not dated).
 * The score thresholds (score-mid, score-high) are each a whole number, may be negative (blank: none; not dated).
 * The score log switch (score-log) is on or blank (off; not dated): while on, changing the sheet's
 * today writes each person's score on the day being left (SCORE lines); anything else is refused.
 * The alert threshold is 0.00 or more with up to two decimals (blank: off; not dated).
 * The fiscal year start month is a whole month 1 to 12 (not dated; 1 unless set); anything else is refused.
 * The rounding mode is half-up or half-even (blank: none, the policy date rounds), dated like the
 * floor; anything else is refused.
 * The review threshold is 0.00 or more with up to two decimals (blank: none), dated like the floor:
 * a claim whose due is above the one in force on its date goes to REVIEW when opened.
 * The proof kinds are a comma separated list of proof kinds, each receipt or photo (blank: none;
 * not dated): while set, a claim above the proof threshold needs a proof of each before it can be
 * settled or approved; anything else is refused.
 * The default grade is A, B or C (blank: A; not dated): the grade of a person the quick-add bar
 * adds, and of an import line with a blank grade; anything else is refused.
 * The pot is 0.00 or more with up to two decimals (blank: none; not dated): each balanced pool shares it out.
 * Each permission (perm-open, perm-settle, perm-void, perm-reassign, perm-close, perm-reopen, perm-today) is a
 * comma separated list of roles (clerk, steward) that may take that action; blank: the standing rule.
 * Each figure setting (the clerk limit, the floor, the terms, each grade's terms, the late percent,
 * the cap, the proof threshold, the note threshold: 0.00 or more with up to two decimals, blank: none) has a from-date: a yyyy-MM-dd date it is recorded from (blank: the sheet's today).
 */
public record SettingsRequest(
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String clerkLimit,
        @Pattern(regexp = "\\s*(\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String floor,
        @Pattern(regexp = "\\s*\\d{1,5}\\s*") String terms,
        @Pattern(regexp = "\\s*(\\d{1,4}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String latePct,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String policyDate,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String periodNumberingFrom,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String termsA,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String termsB,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String termsC,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String cap,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String clerkLimitFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String floorFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String termsFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String latePctFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String termsAFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String termsBFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String termsCFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String capFrom,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String proofThreshold,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String proofThresholdFrom,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String graceDays,
        @Size(max = 200) String permOpen,
        @Size(max = 200) String permSettle,
        @Size(max = 200) String permVoid,
        @Size(max = 200) String permReassign,
        @Size(max = 200) String permClose,
        @Size(max = 200) String permReopen,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String noteThreshold,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String noteThresholdFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String entryDate,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String graceA,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String graceB,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String graceC,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String graceAFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String graceBFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String graceCFrom,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String proofThresholdA,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String proofThresholdB,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String proofThresholdC,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String proofThresholdAFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String proofThresholdBFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String proofThresholdCFrom,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String pot,
        @Size(max = 200) String parent,
        @Pattern(regexp = "\\s*\\d{1,2}\\s*") String fiscalStartMonth,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String alertThreshold,
        @Pattern(regexp = "\\s*((half-up|half-even)\\s*)?") String rounding,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String roundingFrom,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String reviewThreshold,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String reviewThresholdFrom,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String escalateAfter,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String reviewSla,
        @Pattern(regexp = "\\s*((receipt|photo)\\s*(,\\s*(receipt|photo)\\s*)*)?") String proofKinds,
        @Pattern(regexp = "\\s*([A-Z]{1,3}\\s*)?") String defaultGrade,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String clerkLimitA,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String clerkLimitB,
        @Pattern(regexp = "\\s*((\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*)?") String clerkLimitC,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String clerkLimitAFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String clerkLimitBFrom,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String clerkLimitCFrom,
        @Pattern(regexp = "\\s*(-?\\d{1,6}\\s*)?") String scoreMid,
        @Pattern(regexp = "\\s*(-?\\d{1,6}\\s*)?") String scoreHigh,
        @Pattern(regexp = "\\s*(on\\s*)?") String scoreLog,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String maxOpen,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String pendingSla,
        @Size(max = 200) String permToday) {
}
