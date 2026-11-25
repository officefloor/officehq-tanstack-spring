package net.officefloor.hq.app.role;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's settings (its clerk limit) and the roles it gives user names. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}")
public class RoleController {

    /** A value of a setting recorded from a date: the value as written (null: none). */
    public record DatedValue(LocalDate from, String value) {}

    /** The sheet's settings as the screen shows them, each the value in force on the sheet's today:
     *  the clerk limit and cap with two decimals (null: none), the floor and late percent with two
     *  decimals, the terms in days, and each grade's own terms (a grade without none in force today is
     *  left out). Also the values recorded for the floor and the late percent, by from-date, so the
     *  screen can tell the ones in force on a claim's date. */
    public record SettingsView(String clerkLimit, String floor, int terms, String latePct, LocalDate policyDate,
            LocalDate periodNumberingFrom, java.util.Map<String, Integer> gradeTerms, String cap,
            List<DatedValue> floorFrom, List<DatedValue> latePctFrom, String proofThreshold,
            java.util.Map<String, String> perms, Integer graceDays, String noteThreshold,
            LocalDate entryDate, java.util.Map<String, Integer> gradeGrace,
            java.util.Map<String, List<DatedValue>> gradeGraceFrom,
            java.util.Map<String, String> gradeProofThreshold, String pot, String parent,
            int fiscalStartMonth, String alertThreshold, String rounding, List<DatedValue> roundingFrom,
            String reviewThreshold, Integer escalateAfter, Integer reviewSla, String proofKinds,
            String defaultGrade, java.util.Map<String, String> gradeClerkLimit, Integer scoreMid, Integer scoreHigh,
            String scoreLog, Integer maxOpen, Integer pendingSla, List<DatedValue> capFrom,
            int policyVersion, List<LocalDate> policyFrom) {
        static SettingsView of(Sheet s) {
            LocalDate today = s.getToday();
            java.util.Map<String, Integer> gradeTerms = new java.util.TreeMap<>();
            for (String g : s.settingGrades()) {
                Integer own = s.gradeTermsOn(g, today);
                if (own != null) {
                    gradeTerms.put(g, own);
                }
            }
            return new SettingsView(s.getClerkLimit() == null ? null : s.getClerkLimit().setScale(2).toPlainString(),
                    s.floorOn(today).setScale(2).toPlainString(), s.termsOn(today),
                    s.latePctOn(today).setScale(2).toPlainString(),
                    s.getPolicyDate(), s.getPeriodNumberingFrom(), gradeTerms,
                    s.getCap() == null ? null : s.getCap().setScale(2).toPlainString(),
                    history(s, Sheet.FLOOR), history(s, Sheet.LATE_PCT),
                    s.proofThresholdOn(today) == null ? null : s.proofThresholdOn(today).setScale(2).toPlainString(),
                    perms(s), s.getGraceDays(),
                    s.noteThresholdOn(today) == null ? null : s.noteThresholdOn(today).setScale(2).toPlainString(),
                    s.getEntryDate(), gradeGrace(s, today), gradeGraceFrom(s), gradeProofThreshold(s, today),
                    s.getPot() == null ? null : s.getPot().setScale(2).toPlainString(), s.getParent(),
                    s.getFiscalStartMonth(),
                    s.getAlertThreshold() == null ? null : s.getAlertThreshold().setScale(2).toPlainString(),
                    s.roundingOn(today), history(s, Sheet.ROUNDING),
                    s.reviewThresholdOn(today) == null ? null : s.reviewThresholdOn(today).setScale(2).toPlainString(),
                    s.getEscalateAfter(), s.getReviewSla(), s.getProofKindsValue(),
                    s.getDefaultGradeValue(), gradeClerkLimit(s), s.getScoreMid(), s.getScoreHigh(),
                    s.getScoreLogValue(), s.getMaxOpen(), s.getPendingSla(), history(s, Sheet.CAP),
                    s.policyVersion(), s.policyVersions());
        }

        /** Each grade's own clerk limit in force on the sheet's today (a grade with none then is left out). */
        private static java.util.Map<String, String> gradeClerkLimit(Sheet s) {
            java.util.Map<String, String> limits = new java.util.TreeMap<>();
            for (String g : s.settingGrades()) {
                BigDecimal own = s.gradeClerkLimit(g);
                if (own != null) {
                    limits.put(g, own.setScale(2).toPlainString());
                }
            }
            return limits;
        }

        /** Each grade's grace days in force on the date (a grade with none then is left out). */
        private static java.util.Map<String, Integer> gradeGrace(Sheet s, LocalDate date) {
            java.util.Map<String, Integer> grace = new java.util.TreeMap<>();
            for (String g : s.settingGrades()) {
                Integer own = s.gradeGraceOn(g, date);
                if (own != null) {
                    grace.put(g, own);
                }
            }
            return grace;
        }

        /** Each grade's own proof threshold in force on the date (a grade with none then is left out). */
        private static java.util.Map<String, String> gradeProofThreshold(Sheet s, LocalDate date) {
            java.util.Map<String, String> thresholds = new java.util.TreeMap<>();
            for (String g : s.settingGrades()) {
                BigDecimal own = s.gradeProofThresholdOn(g, date);
                if (own != null) {
                    thresholds.put(g, own.setScale(2).toPlainString());
                }
            }
            return thresholds;
        }

        /** Each grade's grace days recorded, by from-date (a null value: none from then). */
        private static java.util.Map<String, List<DatedValue>> gradeGraceFrom(Sheet s) {
            java.util.Map<String, List<DatedValue>> from = new java.util.TreeMap<>();
            for (String g : s.settingGrades()) {
                List<DatedValue> h = history(s, Sheet.gradeGraceKey(g));
                if (!h.isEmpty()) {
                    from.put(g, h);
                }
            }
            return from;
        }

        /** Each action's entry in the permission matrix as written ("": the standing rule). */
        private static java.util.Map<String, String> perms(Sheet s) {
            java.util.Map<String, String> perms = new java.util.LinkedHashMap<>();
            for (String action : Sheet.PERM_ACTIONS) {
                String v = s.permission(action);
                perms.put(action, v == null ? "" : v);
            }
            return perms;
        }

        private static List<DatedValue> history(Sheet s, String key) {
            return s.history(key).stream().map(v -> new DatedValue(v.getFromDate(), v.getValue())).toList();
        }
    }

    /** A clerk limit: 0.00 or more with up to two decimals; null for no limit. From a date (null: the sheet's today). */
    public record ClerkLimitRequest(@DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value, LocalDate from) {}

    /** A floor: 0.00 or more with up to two decimals. From a date (null: the sheet's today). */
    public record FloorRequest(@NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value, LocalDate from) {}

    /** A cap: 0.00 or more with up to two decimals; null for no cap. From a date (null: the sheet's today). */
    public record CapRequest(@DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value, LocalDate from) {}

    /** A proof threshold: 0.00 or more with up to two decimals; null for none. From a date (null: the sheet's today). */
    public record ProofThresholdRequest(@DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value, LocalDate from) {}

    /** A note threshold: 0.00 or more with up to two decimals; null for none. From a date (null: the sheet's today). */
    public record NoteThresholdRequest(@DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value, LocalDate from) {}

    /** A review threshold: 0.00 or more with up to two decimals; null for none. From a date (null: the sheet's today). */
    public record ReviewThresholdRequest(@DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value, LocalDate from) {}

    /** Terms: a whole number of days, 0 or more. From a date (null: the sheet's today). */
    public record TermsRequest(@NotNull @Min(0) @Max(36500) Integer value, LocalDate from) {}

    /** A late percent: 0.00 or more with up to two decimals. From a date (null: the sheet's today). */
    public record LatePctRequest(@NotNull @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal value, LocalDate from) {}

    /** A pot: 0.00 or more with up to two decimals; null for blank (none). Not dated. */
    public record PotRequest(@DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value) {}

    /** An alert threshold: 0.00 or more with up to two decimals; null for blank (off). Not dated. */
    public record AlertThresholdRequest(@DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value) {}

    /** A fiscal year start month: 1 to 12. Not dated. */
    public record FiscalStartMonthRequest(@NotNull @Min(1) @Max(12) Integer value) {}

    /** A parent sheet id: blank or null for none. */
    public record ParentRequest(@Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]*") String value) {}

    /** Grace days: a whole number of days, 0 or more; null for blank (off). */
    public record GraceDaysRequest(@Min(0) @Max(36500) Integer value) {}

    /** The escalation gap: a whole number of days, 0 or more; null for blank (off). */
    public record EscalateAfterRequest(@Min(0) @Max(36500) Integer value) {}

    /** The maximum of open claims per person: a whole number, 0 or more; null for blank (none). */
    public record MaxOpenRequest(@Min(0) @Max(1000000) Integer value) {}

    /** A score threshold: a whole number; null for blank. */
    public record ScoreThresholdRequest(@Min(-1000000000) @Max(1000000000) Integer value) {}

    /** The score log switch: "on", or null or blank for off. */
    public record ScoreLogRequest(@Size(max = 10) @Pattern(regexp = "\\s*|\\s*on\\s*") String value) {}

    public record ReviewSlaRequest(@Min(0) @Max(36500) Integer value) {}

    public record PendingSlaRequest(@Min(0) @Max(36500) Integer value) {}

    /** A grade's grace days: a whole number of days, 0 or more; null for blank (none). From a date (null: the sheet's today). */
    public record GradeGraceRequest(@Min(0) @Max(36500) Integer value, LocalDate from) {}

    /** A rounding mode: half-up or half-even; null or blank for none. From a date (null: the sheet's today). */
    public record RoundingRequest(@Pattern(regexp = "\\s*|half-up|half-even") String value, LocalDate from) {}

    /** A rounding policy date; null for blank (the sheet's today). */
    public record PolicyDateRequest(LocalDate value) {}

    /** A period-numbering-from date; null for blank (off). */
    public record PeriodNumberingFromRequest(LocalDate value) {}

    /** An entry date; null for blank (off). */
    public record EntryDateRequest(LocalDate value) {}

    /** An entry of the permission matrix: a comma separated list of roles; blank for the standing rule. */
    public record PermissionRequest(@NotNull @Size(max = 30)
            @Pattern(regexp = "\\s*|\\s*(clerk|steward)\\s*(,\\s*(clerk|steward)\\s*)*") String value) {}

    /** The proof kinds: a comma separated list of receipt and photo; blank for none. */
    public record ProofKindsRequest(@NotNull @Size(max = 30)
            @Pattern(regexp = "\\s*|\\s*(receipt|photo)\\s*(,\\s*(receipt|photo)\\s*)*") String value) {}

    /** The default grade: one of the grades; blank for A. */
    public record DefaultGradeRequest(@NotNull @Size(max = 10)
            @Pattern(regexp = "\\s*|\\s*[A-Z]{1,3}\\s*") String value) {}

    public record RoleView(String user, String role) {
        static RoleView of(SheetRole r) {
            return new RoleView(r.getUserName(), r.getRole());
        }
    }

    public record RoleRequest(@NotNull @Pattern(regexp = "clerk|steward|viewer|restricted") String role) {}

    public record DelegationView(String steward, String user, LocalDate from, LocalDate to) {
        static DelegationView of(Delegation d) {
            return new DelegationView(d.getSteward(), d.getUserName(), d.getFromDate(), d.getToDate());
        }
    }

    /** A delegation of the steward role: the user, from a date (null: the sheet's today) to a date. */
    public record DelegateRequest(@NotBlank @Size(max = 100) String user, LocalDate from, @NotNull LocalDate to) {}

    private final RoleService service;
    private final SheetService sheets;

    private final net.officefloor.hq.app.claim.ClaimRepository claims;

    public RoleController(RoleService service, SheetService sheets, net.officefloor.hq.app.claim.ClaimRepository claims) {
        this.claims = claims;
        this.service = service;
        this.sheets = sheets;
    }

    /** One policy version: its number, from-date (null: from the start), the setting it changed and
     *  its value, and how many of the sheet's claims fall under it (the version in force on their date). */
    public record PolicyVersionView(int version, LocalDate from, String key, String value, long claims) {}

    @GetMapping("/policy")
    public List<PolicyVersionView> policy(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        Sheet s = sheets.load(sheetId, user.trim());
        java.util.Map<Integer, Long> counts = claims.findBySheetIdOrderByIdDesc(sheetId).stream()
                .collect(java.util.stream.Collectors.groupingBy(c -> s.policyVersionOn(c.getDate()),
                        java.util.stream.Collectors.counting()));
        List<net.officefloor.hq.app.sheet.SheetSettingChange> changes = s.policyChanges();
        List<PolicyVersionView> lines = new java.util.ArrayList<>();
        for (int i = 0; i < changes.size(); i++) {
            var c = changes.get(i);
            LocalDate from = c.getFromDate() == null || c.getFromDate().equals(Sheet.UNDATED) ? null : c.getFromDate();
            lines.add(new PolicyVersionView(i + 1, from, c.getKey(), c.getValue(), counts.getOrDefault(i + 1, 0L)));
        }
        return lines;
    }

    @GetMapping("/settings")
    public SettingsView settings(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return SettingsView.of(sheets.load(sheetId, user.trim()));
    }

    @PutMapping("/settings/clerk-limit")
    public SettingsView setClerkLimit(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ClerkLimitRequest body) {
        return SettingsView.of(service.setClerkLimit(sheetId, user.trim(), body.value(), body.from()));
    }

    @PutMapping("/settings/floor")
    public SettingsView setFloor(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid FloorRequest body) {
        return SettingsView.of(service.setFloor(sheetId, user.trim(), body.value(), body.from()));
    }

    @PutMapping("/settings/cap")
    public SettingsView setCap(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid CapRequest body) {
        return SettingsView.of(service.setCap(sheetId, user.trim(), body.value(), body.from()));
    }

    @PutMapping("/settings/proof-threshold")
    public SettingsView setProofThreshold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ProofThresholdRequest body) {
        return SettingsView.of(service.setProofThreshold(sheetId, user.trim(), body.value(), body.from()));
    }

    @PutMapping("/settings/note-threshold")
    public SettingsView setNoteThreshold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid NoteThresholdRequest body) {
        return SettingsView.of(service.setNoteThreshold(sheetId, user.trim(), body.value(), body.from()));
    }

    @PutMapping("/settings/review-threshold")
    public SettingsView setReviewThreshold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ReviewThresholdRequest body) {
        return SettingsView.of(service.setReviewThreshold(sheetId, user.trim(), body.value(), body.from()));
    }

    @PutMapping("/settings/terms")
    public SettingsView setTerms(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid TermsRequest body) {
        return SettingsView.of(service.setTerms(sheetId, user.trim(), body.value(), body.from()));
    }

    @PutMapping("/settings/terms/{grade}")
    public SettingsView setGradeTerms(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid TermsRequest body) {
        return SettingsView.of(service.setGradeTerms(sheetId, user.trim(), grade, body.value(), body.from()));
    }

    @PutMapping("/settings/grace/{grade}")
    public SettingsView setGradeGrace(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid GradeGraceRequest body) {
        return SettingsView.of(service.setGradeGrace(sheetId, user.trim(), grade, body.value(), body.from()));
    }

    @PutMapping("/settings/clerk-limit/{grade}")
    public SettingsView setGradeClerkLimit(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ClerkLimitRequest body) {
        return SettingsView.of(service.setGradeClerkLimit(sheetId, user.trim(), grade, body.value(), body.from()));
    }

    @PutMapping("/settings/proof-threshold/{grade}")
    public SettingsView setGradeProofThreshold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ProofThresholdRequest body) {
        return SettingsView.of(service.setGradeProofThreshold(sheetId, user.trim(), grade, body.value(), body.from()));
    }

    @PutMapping("/settings/late-pct")
    public SettingsView setLatePct(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid LatePctRequest body) {
        return SettingsView.of(service.setLatePct(sheetId, user.trim(), body.value(), body.from()));
    }

    @PutMapping("/settings/rounding")
    public SettingsView setRounding(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid RoundingRequest body) {
        return SettingsView.of(service.setRounding(sheetId, user.trim(), body.value(), body.from()));
    }

    @PutMapping("/settings/policy-date")
    public SettingsView setPolicyDate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PolicyDateRequest body) {
        return SettingsView.of(service.setPolicyDate(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/period-numbering-from")
    public SettingsView setPeriodNumberingFrom(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PeriodNumberingFromRequest body) {
        return SettingsView.of(service.setPeriodNumberingFrom(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/entry-date")
    public SettingsView setEntryDate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid EntryDateRequest body) {
        return SettingsView.of(service.setEntryDate(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/grace-days")
    public SettingsView setGraceDays(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid GraceDaysRequest body) {
        return SettingsView.of(service.setGraceDays(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/max-open")
    public SettingsView setMaxOpen(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid MaxOpenRequest body) {
        return SettingsView.of(service.setMaxOpen(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/escalate-after")
    public SettingsView setEscalateAfter(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid EscalateAfterRequest body) {
        return SettingsView.of(service.setEscalateAfter(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/score-mid")
    public SettingsView setScoreMid(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ScoreThresholdRequest body) {
        return SettingsView.of(service.setScoreThreshold(sheetId, user.trim(), Sheet.SCORE_MID, body.value()));
    }

    @PutMapping("/settings/score-high")
    public SettingsView setScoreHigh(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ScoreThresholdRequest body) {
        return SettingsView.of(service.setScoreThreshold(sheetId, user.trim(), Sheet.SCORE_HIGH, body.value()));
    }

    @PutMapping("/settings/score-log")
    public SettingsView setScoreLog(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ScoreLogRequest body) {
        return SettingsView.of(service.setScoreLog(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/review-sla")
    public SettingsView setReviewSla(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ReviewSlaRequest body) {
        return SettingsView.of(service.setReviewSla(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/pending-sla")
    public SettingsView setPendingSla(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PendingSlaRequest body) {
        return SettingsView.of(service.setPendingSla(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/pot")
    public SettingsView setPot(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PotRequest body) {
        return SettingsView.of(service.setPot(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/alert-threshold")
    public SettingsView setAlertThreshold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid AlertThresholdRequest body) {
        return SettingsView.of(service.setAlertThreshold(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/fiscal-start-month")
    public SettingsView setFiscalStartMonth(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid FiscalStartMonthRequest body) {
        return SettingsView.of(service.setFiscalStartMonth(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/parent")
    public SettingsView setParent(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ParentRequest body) {
        return SettingsView.of(service.setParent(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/proof-kinds")
    public SettingsView setProofKinds(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ProofKindsRequest body) {
        return SettingsView.of(service.setProofKinds(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/default-grade")
    public SettingsView setDefaultGrade(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid DefaultGradeRequest body) {
        return SettingsView.of(service.setDefaultGrade(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/perm/{action}")
    public SettingsView setPermission(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable @NotNull @Pattern(regexp = "open|settle|void|reassign|close|reopen|today") String action,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PermissionRequest body) {
        return SettingsView.of(service.setPermission(sheetId, user.trim(), action, body.value()));
    }

    @GetMapping("/roles")
    public List<RoleView> roles(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.list(sheetId, user.trim()).stream().map(RoleView::of).toList();
    }

    @PutMapping("/roles/{name}")
    public RoleView setRole(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable @NotBlank @Size(max = 100) String name,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid RoleRequest body) {
        return RoleView.of(service.setRole(sheetId, user.trim(), name.trim(), body.role()));
    }

    @GetMapping("/delegations")
    public List<DelegationView> delegations(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.delegations(sheetId, user.trim()).stream().map(DelegationView::of).toList();
    }

    @PostMapping("/delegations")
    public DelegationView delegate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid DelegateRequest body) {
        return DelegationView.of(service.delegate(sheetId, user.trim(), body.user().trim(), body.from(), body.to()));
    }
}
