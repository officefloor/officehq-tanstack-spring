package net.officefloor.hq.app.access;

import jakarta.validation.constraints.Pattern;

/**
 * The settings form: each setting given is saved, one left out (null) is unchanged. The clerk
 * limit is 0.00 or more with up to two decimals (blank: no limit); the floor is 0.00 or more with
 * up to two decimals and may not be blank; the terms are a whole number of days, 0 or more, and may
 * not be blank; the late percent is 0.00 or more with up to two decimals and may not be blank; the policy date is a yyyy-MM-dd date (blank: the sheet's today); the period numbering from-date is a
 * yyyy-MM-dd date (blank: off); the terms of grade A, B or C are a whole number of days, 0 or more
 * (blank: the grade uses the sheet's terms); the cap is 0.00 or more with up to two decimals (blank: none).
 * Each figure setting (the clerk limit, the floor, the terms, each grade's terms, the late percent,
 * the cap, the proof threshold: 0.00 or more with up to two decimals, blank: none) has a from-date: a yyyy-MM-dd date it is recorded from (blank: the sheet's today).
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
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String proofThresholdFrom) {
}
