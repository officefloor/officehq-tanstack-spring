package net.officefloor.hq.app.access;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.officefloor.hq.app.setting.DatedSettings;
import net.officefloor.hq.app.setting.PolicyVersion;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class AccessController {

    /** A role assigned to a user name: clerk or steward. */
    public record RoleRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 20) String role) {
    }

    /** A delegation of the steward role, as entered: dates YYYY-MM-DD; a blank from-date is the
     *  sheet's today. */
    public record DelegateRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 200) String name,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
            @NotBlank @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String to) {

        LocalDate fromValue() {
            return from == null || from.isBlank() ? null : date(from);
        }

        LocalDate toValue() {
            return date(to);
        }

        private static LocalDate date(String value) {
            try {
                return LocalDate.parse(value.trim());
            } catch (DateTimeParseException e) {
                throw new InvalidDelegationException("Not a date: " + value);
            }
        }
    }

    public record DelegationView(long id, String user, String steward, String from, String to) {
        static DelegationView of(Delegation d) {
            return new DelegationView(d.getId(), d.getUser(), d.getSteward(), d.getFrom().toString(),
                    d.getTo().toString());
        }
    }

    public record RoleView(String user, String role) {
        static RoleView of(RoleAssignment a) {
            return new RoleView(a.getUser(), a.getRole().name());
        }
    }

    /** The settings to save, as entered; a setting left out (null) is left as it is. The clerk limit is
     *  a number 0.00 or more with up to two decimals, or blank for no limit; the floor a number 0.00
     *  or more with up to two decimals. */
    public record SettingsRequest(@NotBlank @Size(max = 200) String user,
            @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String clerkLimit,
            @Pattern(regexp = "\\s*\\d{1,15}(\\.\\d{1,2})?\\s*") String floor,
            @Pattern(regexp = "\\s*\\d{1,5}\\s*") String terms,
            @Pattern(regexp = "\\s*\\d{1,5}(\\.\\d{1,2})?\\s*") String latePct,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String policyDate,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String periodNumberingFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String entryDate,
            Map<@Pattern(regexp = "[ABC]") String, @NotNull @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String> gradeTerms,
            @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String cap,
            @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String proofThreshold,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String graceDays,
            @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String noteThreshold,
            @Pattern(regexp = "\\s*(half-up|half-even)?\\s*") String rounding,
            Map<@Pattern(regexp = "[ABC]") String, @NotNull @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String> gradeGrace,
            Map<@Pattern(regexp = "[ABC]") String, @NotNull @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String> gradeProofThreshold,
            Map<@Pattern(regexp = "floor|late-pct|terms|terms-[ABC]|grace-[ABC]|clerk-limit|clerk-limit-[ABC]|cap|proof-threshold|proof-threshold-[ABC]|note-threshold|rounding|review-threshold") String,
                    @NotNull @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String> from,
            Map<@Pattern(regexp = "open|settle|void|reassign|close|reopen|today") String,
                    @NotNull @Size(max = 200) String> permissions,
            @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String pot,
            @Size(max = 255) String parent,
            @Pattern(regexp = "\\s*(0?[1-9]|1[0-2])\\s*") String fiscalStartMonth,
            @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String alertThreshold,
            @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String reviewThreshold,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String escalateAfter,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String reviewSla,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String pendingSla,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String maxOpen,
            @Pattern(regexp = "\\s*(-?\\d{1,9})?\\s*") String scoreMid,
            @Pattern(regexp = "\\s*(-?\\d{1,9})?\\s*") String scoreHigh,
            @Pattern(regexp = "\\s*(on)?\\s*") String scoreLog,
            @Size(max = 100) String proofKinds,
            @Pattern(regexp = "\\s*([ABCabc])?\\s*") String defaultGrade,
            Map<@Pattern(regexp = "[ABC]") String, @NotNull @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String> gradeClerkLimit) {

        /** Each grade's own clerk limit entered, by grade; null for a grade whose limit was cleared (blank). */
        Map<String, BigDecimal> gradeClerkLimitValue() {
            Map<String, BigDecimal> byGrade = new LinkedHashMap<>();
            if (gradeClerkLimit != null) {
                new TreeMap<>(gradeClerkLimit).forEach((grade, amount) -> byGrade.put(grade,
                        amount.isBlank() ? null : new BigDecimal(amount.trim()).setScale(2)));
            }
            return byGrade;
        }

        /** The review SLA entered; null when blank (none). */
        Integer reviewSlaValue() {
            return reviewSla == null || reviewSla.isBlank() ? null : Integer.valueOf(reviewSla.trim());
        }

        /** The pending SLA entered; null when blank (none). */
        Integer pendingSlaValue() {
            return pendingSla == null || pendingSla.isBlank() ? null : Integer.valueOf(pendingSla.trim());
        }

        /** The most open claims per person entered; null when blank (none). */
        Integer maxOpenValue() {
            return maxOpen == null || maxOpen.isBlank() ? null : Integer.valueOf(maxOpen.trim());
        }

        /** The mid score threshold entered; null when blank. */
        Integer scoreMidValue() {
            return scoreMid == null || scoreMid.isBlank() ? null : Integer.valueOf(scoreMid.trim());
        }

        /** The high score threshold entered; null when blank. */
        Integer scoreHighValue() {
            return scoreHigh == null || scoreHigh.isBlank() ? null : Integer.valueOf(scoreHigh.trim());
        }

        /** Whether the score log switch entered is on (blank: off). */
        boolean scoreLogValue() {
            return scoreLog != null && !scoreLog.isBlank();
        }

        /** The escalation gap entered; null when blank (off). */
        Integer escalateAfterValue() {
            return escalateAfter == null || escalateAfter.isBlank() ? null : Integer.valueOf(escalateAfter.trim());
        }

        /** The review threshold entered; null when blank (none). */
        BigDecimal reviewThresholdValue() {
            return reviewThreshold == null || reviewThreshold.isBlank() ? null
                    : new BigDecimal(reviewThreshold.trim()).setScale(2);
        }

        /** The alert threshold entered; null when blank (off). */
        BigDecimal alertThresholdValue() {
            return alertThreshold == null || alertThreshold.isBlank() ? null
                    : new BigDecimal(alertThreshold.trim()).setScale(2);
        }

        /** The fiscal year start month entered; null when left out. */
        Integer fiscalStartMonthValue() {
            return fiscalStartMonth == null ? null : Integer.valueOf(fiscalStartMonth.trim());
        }

        /** The pot entered; null when blank (none). */
        BigDecimal potValue() {
            return pot == null || pot.isBlank() ? null : new BigDecimal(pot.trim()).setScale(2);
        }

        /** The permission matrix entries entered, by action; an action left out is left as it is. */
        Map<Action, String> permissionsValue() {
            Map<Action, String> byAction = new java.util.EnumMap<>(Action.class);
            if (permissions != null) {
                permissions.forEach((key, roles) -> byAction.put(Action.of(key), roles));
            }
            return byAction;
        }

        /** The from-date entered for each dated setting, by key; a key left blank is not here (the
         *  sheet's today). */
        Map<String, LocalDate> fromValue() {
            Map<String, LocalDate> byKey = new LinkedHashMap<>();
            if (from != null) {
                from.forEach((key, date) -> {
                    if (!date.isBlank()) {
                        try {
                            byKey.put(key, LocalDate.parse(date.trim()));
                        } catch (DateTimeParseException e) {
                            throw new InvalidPolicyDateException(date);
                        }
                    }
                });
            }
            return byKey;
        }

        /** The proof threshold entered; null when blank (none). */
        BigDecimal proofThresholdValue() {
            return proofThreshold == null || proofThreshold.isBlank() ? null
                    : new BigDecimal(proofThreshold.trim()).setScale(2);
        }

        /** The note threshold entered; null when blank (none). */
        BigDecimal noteThresholdValue() {
            return noteThreshold == null || noteThreshold.isBlank() ? null
                    : new BigDecimal(noteThreshold.trim()).setScale(2);
        }

        /** The rounding mode entered; null when blank (none). */
        String roundingValue() {
            return rounding == null || rounding.isBlank() ? null : rounding.trim();
        }

        /** The grace days entered; null when blank (off). */
        Integer graceDaysValue() {
            return graceDays == null || graceDays.isBlank() ? null : Integer.valueOf(graceDays.trim());
        }

        /** The cap entered; null when blank (none). */
        BigDecimal capValue() {
            return cap == null || cap.isBlank() ? null : new BigDecimal(cap.trim()).setScale(2);
        }

        /** Each grade's own terms entered, by grade; null for a grade whose terms were cleared (blank). */
        Map<String, Integer> gradeTermsValue() {
            Map<String, Integer> byGrade = new LinkedHashMap<>();
            if (gradeTerms != null) {
                new TreeMap<>(gradeTerms).forEach((grade, days) ->
                        byGrade.put(grade, days.isBlank() ? null : Integer.valueOf(days.trim())));
            }
            return byGrade;
        }

        /** Each grade's grace days entered, by grade; null for a grade whose grace was cleared (blank). */
        Map<String, Integer> gradeGraceValue() {
            Map<String, Integer> byGrade = new LinkedHashMap<>();
            if (gradeGrace != null) {
                new TreeMap<>(gradeGrace).forEach((grade, days) ->
                        byGrade.put(grade, days.isBlank() ? null : Integer.valueOf(days.trim())));
            }
            return byGrade;
        }

        /** Each grade's own proof threshold entered, by grade; null for a grade whose threshold was
         *  cleared (blank). */
        Map<String, BigDecimal> gradeProofThresholdValue() {
            Map<String, BigDecimal> byGrade = new LinkedHashMap<>();
            if (gradeProofThreshold != null) {
                new TreeMap<>(gradeProofThreshold).forEach((grade, amount) -> byGrade.put(grade,
                        amount.isBlank() ? null : new BigDecimal(amount.trim()).setScale(2)));
            }
            return byGrade;
        }

        /** The period numbering from-date entered; null when blank (off). */
        LocalDate periodNumberingFromValue() {
            if (periodNumberingFrom == null || periodNumberingFrom.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(periodNumberingFrom.trim());
            } catch (DateTimeParseException e) {
                throw new InvalidPolicyDateException(periodNumberingFrom);
            }
        }

        /** The entry date entered; null when blank (off). */
        LocalDate entryDateValue() {
            if (entryDate == null || entryDate.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(entryDate.trim());
            } catch (DateTimeParseException e) {
                throw new InvalidPolicyDateException(entryDate);
            }
        }

        /** The policy date entered; null when blank. */
        LocalDate policyDateValue() {
            if (policyDate == null || policyDate.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(policyDate.trim());
            } catch (DateTimeParseException e) {
                throw new InvalidPolicyDateException(policyDate);
            }
        }

        BigDecimal latePctValue() {
            return latePct == null ? null : new BigDecimal(latePct.trim()).setScale(2);
        }

        BigDecimal clerkLimitValue() {
            return clerkLimit == null || clerkLimit.isBlank() ? null : new BigDecimal(clerkLimit.trim()).setScale(2);
        }

        Integer termsValue() {
            return terms == null ? null : Integer.valueOf(terms.trim());
        }

        BigDecimal floorValue() {
            return floor == null ? null : new BigDecimal(floor.trim()).setScale(2);
        }
    }

    /** The sheet's settings: the clerk limit with two decimals (null for no limit) and the floor with
     *  two decimals, the terms in days and the late percent with two decimals. */
    public record SettingsView(String clerkLimit, String floor, String terms, String latePct, String policyDate,
            String periodNumberingFrom, Map<String, String> gradeTerms, String cap, String proofThreshold,
            String graceDays, Map<String, String> permissions, String noteThreshold, String entryDate,
            Map<String, String> gradeGrace, Map<String, String> gradeProofThreshold, String pot, String parent,
            String fiscalStartMonth, String alertThreshold, String rounding, String reviewThreshold,
            String escalateAfter, String reviewSla, String proofKinds, String defaultGrade,
            Map<String, String> gradeClerkLimit, String scoreMid, String scoreHigh, String scoreLog, String maxOpen,
            String pendingSla, List<CapStep> caps, List<PolicyVersionView> policyVersions, int policyVersion) {

        /** A value of the cap (two decimals; null when blank: none) from a date on. */
        public record CapStep(String from, String value) {
        }

        /** A policy version: its number, the setting it changed and its from-date (null: none, it counts
         *  on every date). */
        public record PolicyVersionView(int number, String key, String from) {
        }

        static SettingsView of(BigDecimal clerkLimit, BigDecimal floor, int terms, BigDecimal latePct,
                LocalDate policyDate, LocalDate periodNumberingFrom, Map<String, Integer> gradeTerms, BigDecimal cap,
                BigDecimal proofThreshold, Integer graceDays, Map<Action, String> matrix,
                BigDecimal noteThreshold, LocalDate entryDate, Map<String, Integer> gradeGrace,
                Map<String, BigDecimal> gradeProofThreshold, BigDecimal pot, String parent,
                int fiscalStartMonth, BigDecimal alertThreshold, String rounding, BigDecimal reviewThreshold,
                Integer escalateAfter, Integer reviewSla, String proofKinds, String defaultGrade,
                Map<String, BigDecimal> gradeClerkLimit, Integer scoreMid, Integer scoreHigh, boolean scoreLog, Integer maxOpen,
                Integer pendingSla, List<DatedSettings.Step> caps, List<PolicyVersion> versions) {
            Map<String, String> perms = new LinkedHashMap<>();
            matrix.forEach((action, roles) -> perms.put(action.key(), roles));
            Map<String, String> byGrade = new LinkedHashMap<>();
            gradeTerms.forEach((grade, days) -> byGrade.put(grade, Integer.toString(days)));
            Map<String, String> graceByGrade = new LinkedHashMap<>();
            gradeGrace.forEach((grade, days) -> graceByGrade.put(grade, Integer.toString(days)));
            Map<String, String> proofByGrade = new LinkedHashMap<>();
            gradeProofThreshold.forEach((grade, amount) -> proofByGrade.put(grade, amount.setScale(2).toPlainString()));
            Map<String, String> limitByGrade = new LinkedHashMap<>();
            gradeClerkLimit.forEach((grade, amount) -> limitByGrade.put(grade, amount.setScale(2).toPlainString()));
            return new SettingsView(clerkLimit == null ? null : clerkLimit.setScale(2).toPlainString(),
                    floor.setScale(2).toPlainString(), Integer.toString(terms), latePct.setScale(2).toPlainString(),
                    policyDate == null ? "" : policyDate.toString(),
                    periodNumberingFrom == null ? "" : periodNumberingFrom.toString(), byGrade,
                    cap == null ? "" : cap.setScale(2).toPlainString(),
                    proofThreshold == null ? "" : proofThreshold.setScale(2).toPlainString(),
                    graceDays == null ? "" : graceDays.toString(), perms,
                    noteThreshold == null ? "" : noteThreshold.setScale(2).toPlainString(),
                    entryDate == null ? "" : entryDate.toString(), graceByGrade, proofByGrade,
                    pot == null ? "" : pot.setScale(2).toPlainString(), parent == null ? "" : parent,
                    Integer.toString(fiscalStartMonth),
                    alertThreshold == null ? "" : alertThreshold.setScale(2).toPlainString(),
                    rounding == null ? "" : rounding,
                    reviewThreshold == null ? "" : reviewThreshold.setScale(2).toPlainString(),
                    escalateAfter == null ? "" : escalateAfter.toString(),
                    reviewSla == null ? "" : reviewSla.toString(),
                    proofKinds == null ? "" : proofKinds,
                    defaultGrade == null ? "" : defaultGrade, limitByGrade,
                    scoreMid == null ? "" : scoreMid.toString(), scoreHigh == null ? "" : scoreHigh.toString(),
                    scoreLog ? "on" : "", maxOpen == null ? "" : maxOpen.toString(),
                    pendingSla == null ? "" : pendingSla.toString(),
                    caps.stream().map(c -> new CapStep(c.from().toString(),
                            c.value() == null ? null : new BigDecimal(c.value()).setScale(2).toPlainString())).toList(),
                    versions.stream().map(v -> new PolicyVersionView(v.getNumber(), v.getKey(),
                            v.getFrom() == null ? null : v.getFrom().toString())).toList(),
                    versions.size());
        }
    }

    private final AccessService service;

    public AccessController(AccessService service) {
        this.service = service;
    }

    @GetMapping("/roles")
    public List<RoleView> roles(@PathVariable String sheetId) {
        return service.roles(sheetId.trim()).stream().map(RoleView::of).toList();
    }

    /** The user's role on the sheet (clerk unless assigned another; steward while a delegation holds
     *  the sheet's today) — under an as-of date, the role the user had then. */
    @GetMapping("/role")
    public RoleView role(@PathVariable String sheetId, @RequestParam String user) {
        return new RoleView(user.trim(), service.roleOf(sheetId.trim(), user).name());
    }

    @PutMapping("/roles")
    public RoleView setRole(@PathVariable String sheetId, @Valid @RequestBody RoleRequest request) {
        return RoleView.of(service.setRole(sheetId.trim(), request.user(), request.name(), request.role()));
    }

    @GetMapping("/delegations")
    public List<DelegationView> delegations(@PathVariable String sheetId) {
        return service.delegations(sheetId.trim()).stream().map(DelegationView::of).toList();
    }

    @PostMapping("/delegations")
    public DelegationView delegate(@PathVariable String sheetId, @Valid @RequestBody DelegateRequest request) {
        return DelegationView.of(service.delegate(sheetId.trim(), request.user(), request.name(),
                request.fromValue(), request.toValue()));
    }

    @GetMapping("/settings")
    public SettingsView settings(@PathVariable String sheetId) {
        String id = sheetId.trim();
        return SettingsView.of(service.clerkLimit(id), service.floor(id), service.terms(id),
                service.latePct(id), service.policyDate(id), service.periodNumberingFrom(id),
                service.gradeTerms(id), service.cap(id), service.proofThreshold(id),
                service.graceDays(id), service.permissions(id), service.noteThreshold(id),
                service.entryDate(id), service.gradeGrace(id), service.gradeProofThreshold(id), service.pot(id),
                service.parent(id), service.fiscalStartMonth(id), service.alertThreshold(id),
                service.rounding(id), service.reviewThreshold(id), service.escalateAfter(id),
                service.reviewSla(id), service.proofKinds(id),
                service.defaultGradeSetting(id), service.gradeClerkLimit(id),
                service.scoreMid(id), service.scoreHigh(id), service.scoreLog(id), service.maxOpen(id),
                service.pendingSla(id), service.capHistory(id), service.policyVersions(id));
    }

    @PutMapping("/settings")
    public SettingsView saveSettings(@PathVariable String sheetId, @Valid @RequestBody SettingsRequest request) {
        String id = sheetId.trim();
        service.saveSettings(id, request.user(), request.clerkLimit() != null, request.clerkLimitValue(),
                request.floorValue(), request.termsValue(), request.latePctValue(),
                request.policyDate() != null, request.policyDateValue(),
                request.periodNumberingFrom() != null, request.periodNumberingFromValue(),
                request.entryDate() != null, request.entryDateValue(),
                request.gradeTermsValue(), request.cap() != null, request.capValue(),
                request.proofThreshold() != null, request.proofThresholdValue(),
                request.graceDays() != null, request.graceDaysValue(),
                request.noteThreshold() != null, request.noteThresholdValue(), request.gradeGraceValue(),
                request.gradeProofThresholdValue(), request.fromValue(),
                request.permissionsValue(), request.pot() != null, request.potValue(),
                request.parent() != null, request.parent(), request.fiscalStartMonthValue(),
                request.alertThreshold() != null, request.alertThresholdValue(),
                request.rounding() != null, request.roundingValue(),
                request.reviewThreshold() != null, request.reviewThresholdValue(),
                request.escalateAfter() != null, request.escalateAfterValue(),
                request.reviewSla() != null, request.reviewSlaValue(),
                request.pendingSla() != null, request.pendingSlaValue(),
                request.maxOpen() != null, request.maxOpenValue(),
                request.scoreMid() != null, request.scoreMidValue(),
                request.scoreHigh() != null, request.scoreHighValue(),
                request.scoreLog() != null, request.scoreLogValue(),
                request.proofKinds() != null, request.proofKinds(),
                request.defaultGrade() != null, request.defaultGrade(), request.gradeClerkLimitValue());
        return settings(id);
    }
}
