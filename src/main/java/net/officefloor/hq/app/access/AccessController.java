package net.officefloor.hq.app.access;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetSetting;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class AccessController {

    /** Give {@code name} a role; {@code user} is who asks. */
    public record RoleRequest(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 20) String role,
            @NotBlank @Size(max = 200) String user) {
    }

    /** Delegate the steward role to {@code name} from a from-date to a to-date (blank: the sheet's today); {@code user} is who asks. */
    public record DelegateRequest(
            @NotBlank @Size(max = 200) String name,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String to,
            @NotBlank @Size(max = 200) String user) {
    }

    /** A delegation: the user, who delegated, and its from- and to-date. */
    public record DelegationView(long id, String name, String by, String from, String to) {
        static DelegationView of(Delegation d) {
            return new DelegationView(d.getId(), d.getUserName(), d.getDelegatedBy(),
                    d.getFromDate().toString(), d.getToDate().toString());
        }
    }

    public record RoleView(String name, String role) {
        static RoleView of(SheetRole r) {
            return new RoleView(r.getUserName(), r.getRole().name());
        }
    }

    /**
     * The sheet's settings as the form sends them; a setting left out (null) is not changed. A blank
     * clerk limit means no limit; the floor is never blank; the terms are a whole number of days.
     */
    public record SettingsRequest(
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String clerkLimit,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String clerkLimitA,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String clerkLimitB,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String clerkLimitC,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String clerkLimitAFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String clerkLimitBFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String clerkLimitCFrom,
            @Pattern(regexp = "\\s*\\d{1,12}(\\.\\d{1,2})?\\s*") String floor,
            @Pattern(regexp = "\\s*\\d{1,5}\\s*") String terms,
            @Pattern(regexp = "\\s*\\d{1,12}(\\.\\d{1,2})?\\s*") String latePct,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String policyDate,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String periodNumberingFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String entryDate,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String termsA,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String termsB,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String termsC,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String cap,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String clerkLimitFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String floorFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String termsFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String latePctFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String termsAFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String termsBFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String termsCFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String capFrom,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String proofThreshold,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String proofThresholdFrom,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String proofThresholdA,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String proofThresholdB,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String proofThresholdC,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String proofThresholdAFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String proofThresholdBFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String proofThresholdCFrom,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String noteThreshold,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String noteThresholdFrom,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String reviewThreshold,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String reviewThresholdFrom,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String graceDays,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String escalateAfter,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String reviewSla,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*", message = "must be a whole number") String pendingSla,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*", message = "must be a whole number") String maxOpen,
            @Pattern(regexp = "\\s*(on)?\\s*", message = "must be on or blank") String scoreLog,
            @Pattern(regexp = "\\s*(-?\\d{1,9})?\\s*", message = "must be a whole number") String scoreMid,
            @Pattern(regexp = "\\s*(-?\\d{1,9})?\\s*", message = "must be a whole number") String scoreHigh,
            @Pattern(regexp = "\\s*((receipt|photo)\\s*(,\\s*(receipt|photo)\\s*)*)?", message = "must be a comma separated list of receipt and photo") String proofKinds,
            @Pattern(regexp = "\\s*([A-Z]{1,3})?\\s*", message = "must be one of the sheet's grades") String defaultGrade,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String pot,
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String alertThreshold,
            @Pattern(regexp = "\\s*(0?[1-9]|1[0-2])\\s*") String fiscalStartMonth,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String graceA,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String graceB,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String graceC,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String graceAFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String graceBFrom,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String graceCFrom,
            @Pattern(regexp = "\\s*(half-up|half-even)?\\s*", message = "must be half-up or half-even") String rounding,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String roundingFrom,
            @Size(max = 100) String permOpen,
            @Size(max = 100) String permSettle,
            @Size(max = 100) String permVoid,
            @Size(max = 100) String permReassign,
            @Size(max = 100) String permClose,
            @Size(max = 100) String permReopen,
            @Size(max = 100) String permToday,
            @Size(max = 200) String parent,
            @NotBlank @Size(max = 200) String user) {

        /** The parent sheet id sent; null when blank (none). */
        String parentValue() {
            return parent == null || parent.isBlank() ? null : parent.strip();
        }

        /** The period-numbering-from date sent; null when blank (off). */
        LocalDate periodNumberingFromValue() {
            return date(periodNumberingFrom);
        }

        /** The entry date sent; null when blank (off). */
        LocalDate entryDateValue() {
            return date(entryDate);
        }

        static LocalDate date(String value) {
            if (value == null || value.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(value.strip());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + value);
            }
        }

        /** The grace days sent; null when blank (off). */
        Integer graceDaysValue() {
            return graceDays == null || graceDays.isBlank() ? null : Integer.valueOf(graceDays.strip());
        }

        /** The escalation gap sent, in days; null when blank (off). */
        Integer escalateAfterValue() {
            return escalateAfter == null || escalateAfter.isBlank() ? null : Integer.valueOf(escalateAfter.strip());
        }

        /** The review SLA sent, in days; null when blank (none). */
        Integer reviewSlaValue() {
            return reviewSla == null || reviewSla.isBlank() ? null : Integer.valueOf(reviewSla.strip());
        }

        /** The pending SLA sent, in days; null when blank (none). */
        Integer pendingSlaValue() {
            return pendingSla == null || pendingSla.isBlank() ? null : Integer.valueOf(pendingSla.strip());
        }

        /** The maximum of open claims per person sent; null when blank (none). */
        Integer maxOpenValue() {
            return maxOpen == null || maxOpen.isBlank() ? null : Integer.valueOf(maxOpen.strip());
        }

        /** Whether the score log sent is on (blank: off). */
        boolean scoreLogValue() {
            return scoreLog != null && !scoreLog.isBlank();
        }

        /** The mid score threshold sent; null when blank. */
        Integer scoreMidValue() {
            return scoreMid == null || scoreMid.isBlank() ? null : Integer.valueOf(scoreMid.strip());
        }

        /** The high score threshold sent; null when blank. */
        Integer scoreHighValue() {
            return scoreHigh == null || scoreHigh.isBlank() ? null : Integer.valueOf(scoreHigh.strip());
        }

        /** The proof kinds sent, comma separated without spaces; null when blank (none). */
        String proofKindsValue() {
            if (proofKinds == null || proofKinds.isBlank()) {
                return null;
            }
            return java.util.Arrays.stream(proofKinds.split(",")).map(String::strip).distinct()
                    .collect(java.util.stream.Collectors.joining(","));
        }

        /** The default grade sent; null when blank (A). */
        String defaultGradeValue() {
            return defaultGrade == null || defaultGrade.isBlank() ? null : defaultGrade.strip();
        }

        /** The fiscal year start month sent (1 to 12); never blank. */
        Integer fiscalStartMonthValue() {
            return fiscalStartMonth == null ? null : Integer.valueOf(fiscalStartMonth.strip());
        }

        /** The pot sent, with two decimals; null when blank (none). */
        BigDecimal potValue() {
            return pot == null || pot.isBlank() ? null : new BigDecimal(pot.strip()).setScale(2);
        }

        /** The alert threshold sent, with two decimals; null when blank (off). */
        BigDecimal alertThresholdValue() {
            return alertThreshold == null || alertThreshold.isBlank() ? null : new BigDecimal(alertThreshold.strip()).setScale(2);
        }

        /** The policy date sent; null when blank (the sheet's today). */
        LocalDate policyDateValue() {
            if (policyDate == null || policyDate.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(policyDate.strip());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + policyDate);
            }
        }

        /**
         * The dated settings sent, in the order they are saved: the clerk limit, each grade's own clerk limit, the floor, the terms,
         * each grade's own terms, the late percent, the cap, the proof threshold, each grade's own proof threshold, the note threshold, the review threshold, each grade's grace days, the rounding mode. A setting left out (null) is not changed;
         * its from-date left blank is the sheet's today.
         */
        List<AccessService.DatedSetting> dated() {
            List<AccessService.DatedSetting> out = new java.util.ArrayList<>();
            money(out, Sheet.CLERK_LIMIT, clerkLimit, clerkLimitFrom);
            money(out, Sheet.gradeClerkLimitKey("A"), clerkLimitA, clerkLimitAFrom);
            money(out, Sheet.gradeClerkLimitKey("B"), clerkLimitB, clerkLimitBFrom);
            money(out, Sheet.gradeClerkLimitKey("C"), clerkLimitC, clerkLimitCFrom);
            money(out, Sheet.FLOOR, floor, floorFrom);
            days(out, Sheet.TERMS, terms, termsFrom);
            days(out, Sheet.gradeTermsKey("A"), termsA, termsAFrom);
            days(out, Sheet.gradeTermsKey("B"), termsB, termsBFrom);
            days(out, Sheet.gradeTermsKey("C"), termsC, termsCFrom);
            money(out, Sheet.LATE_PCT, latePct, latePctFrom);
            money(out, Sheet.CAP, cap, capFrom);
            money(out, Sheet.PROOF_THRESHOLD, proofThreshold, proofThresholdFrom);
            money(out, Sheet.gradeProofThresholdKey("A"), proofThresholdA, proofThresholdAFrom);
            money(out, Sheet.gradeProofThresholdKey("B"), proofThresholdB, proofThresholdBFrom);
            money(out, Sheet.gradeProofThresholdKey("C"), proofThresholdC, proofThresholdCFrom);
            money(out, Sheet.NOTE_THRESHOLD, noteThreshold, noteThresholdFrom);
            money(out, Sheet.REVIEW_THRESHOLD, reviewThreshold, reviewThresholdFrom);
            days(out, Sheet.gradeGraceKey("A"), graceA, graceAFrom);
            days(out, Sheet.gradeGraceKey("B"), graceB, graceBFrom);
            days(out, Sheet.gradeGraceKey("C"), graceC, graceCFrom);
            if (rounding != null) {
                out.add(new AccessService.DatedSetting(Sheet.ROUNDING, Sheet.roundingCode(rounding),
                        rounding.strip(), date(roundingFrom)));
            }
            return out;
        }

        /**
         * The permission-matrix entries sent, in the order open, settle, void, reassign, close, reopen;
         * one left out (null) is not changed, a blank one goes back to the standing rule. Refused when
         * one names a role that does not exist.
         */
        List<AccessService.Permission> permissions() {
            List<AccessService.Permission> out = new java.util.ArrayList<>();
            String[] sent = { permOpen, permSettle, permVoid, permReassign, permClose, permReopen, permToday };
            for (int i = 0; i < sent.length; i++) {
                if (sent[i] != null) {
                    String roles = AccessService.normaliseRoles(sent[i]);
                    if (roles == null) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such role in: " + sent[i]);
                    }
                    out.add(new AccessService.Permission(Sheet.PERMISSION_ACTIONS.get(i), roles));
                }
            }
            return out;
        }

        private static void money(List<AccessService.DatedSetting> out, String key, String value, String from) {
            if (value != null) {
                BigDecimal v = value.isBlank() ? null : new BigDecimal(value.strip()).setScale(2);
                out.add(new AccessService.DatedSetting(key, v, v == null ? "" : v.toPlainString(), date(from)));
            }
        }

        private static void days(List<AccessService.DatedSetting> out, String key, String value, String from) {
            if (value != null) {
                Integer v = value.isBlank() ? null : Integer.valueOf(value.strip());
                out.add(new AccessService.DatedSetting(key, v == null ? null : BigDecimal.valueOf(v),
                        v == null ? "" : v.toString(), date(from)));
            }
        }
    }

    /** The sheet's settings: {@code history} every recorded value of the dated settings; then each dated one as in force on the sheet's today; {@code clerkLimit} has two decimals, or is null for no limit; {@code floor} has two decimals; {@code terms} is in days; {@code latePct} has two decimals; {@code policyDate} is null when blank (the sheet's today); {@code periodNumberingFrom} is null when blank (off); {@code entryDate} is null when blank (off); {@code termsA}, {@code termsB} and {@code termsC} are a grade's own terms in days, null when it uses the sheet's terms; {@code cap} has two decimals, or is null for no cap; {@code proofThreshold} has two decimals, or is null for none; {@code permOpen} .. {@code permReopen} are the roles that may take each action, comma separated, or null for the standing rule; {@code graceDays} is a whole number of days, or null when off; {@code pot} has two decimals, or is null for none (not dated); {@code noteThreshold} has two decimals, or is null for none; {@code graceA}, {@code graceB} and {@code graceC} are a grade's grace days, null when it has none; {@code proofThresholdA}, {@code proofThresholdB} and {@code proofThresholdC} are a grade's own proof threshold with two decimals, null when it uses the sheet's; {@code parent} is the parent sheet's id, or null for none (not dated); {@code fiscalStartMonth} is the fiscal year's start month, 1 to 12 (1 unless set; not dated); {@code alertThreshold} has two decimals, or is null when off (not dated); {@code rounding} is half-up or half-even, or null for none (claims round by the policy date); {@code reviewThreshold} has two decimals, or is null for none; {@code escalateAfter} is a whole number of days, or null when off (not dated); {@code reviewSla} is a whole number of days, or null for none (not dated); {@code pendingSla} is a whole number of days, or null for none (not dated); {@code maxOpen} is the most OPEN or PENDING claims a person may have, a whole number, or null for none (not dated); {@code scoreMid} and {@code scoreHigh} are the score thresholds, whole numbers, or null when blank (not dated); {@code scoreLog} is on, or null when blank (not dated); {@code proofKinds} is a comma separated list of proof kinds, or null for none (not dated); {@code defaultGrade} is the grade a new person takes when none is given, or null for A (not dated); {@code clerkLimitA}, {@code clerkLimitB} and {@code clerkLimitC} are a grade's own clerk limit with two decimals, null when it uses the sheet's; {@code policyVersions} is the from-date of each policy version in the order made (null: none, in force always), so the current version number is its size. */
    public record SettingsView(List<DatedView> history, String clerkLimit, String floor, int terms, String latePct, String policyDate,
            String periodNumberingFrom, Integer termsA, Integer termsB, Integer termsC, String cap, String proofThreshold,
            String permOpen, String permSettle, String permVoid, String permReassign, String permClose, String permReopen, Integer graceDays, String pot, String noteThreshold, String entryDate,
            Integer graceA, Integer graceB, Integer graceC,
            String proofThresholdA, String proofThresholdB, String proofThresholdC, String parent, int fiscalStartMonth,
            String alertThreshold, String rounding, String reviewThreshold, Integer escalateAfter, Integer reviewSla, String proofKinds, String defaultGrade,
            String clerkLimitA, String clerkLimitB, String clerkLimitC, Integer scoreMid, Integer scoreHigh, String scoreLog, Integer maxOpen, Integer pendingSla, String permToday,
            List<String> policyVersions) {
        static SettingsView of(AccessService.SheetSettings settings) {
            Sheet sheet = settings.sheet();
            java.time.LocalDate today = sheet.getToday();
            List<DatedView> history = sheet.getSettings().stream()
                    .sorted(java.util.Comparator.comparing(SheetSetting::getKey).thenComparing(SheetSetting::getFromDate))
                    .map(DatedView::of).toList();
            return new SettingsView(history, money(sheet.getClerkLimit()), money(sheet.floorOn(today)), sheet.termsOn(today),
                    money(sheet.latePctOn(today)),
                    sheet.getPolicyDate() == null ? null : sheet.getPolicyDate().toString(),
                    sheet.getPeriodNumberingFrom() == null ? null : sheet.getPeriodNumberingFrom().toString(),
                    sheet.gradeTermsOn("A", today), sheet.gradeTermsOn("B", today), sheet.gradeTermsOn("C", today),
                    money(sheet.getCap()), money(sheet.getProofThreshold()),
                    sheet.getPermission("open"), sheet.getPermission("settle"), sheet.getPermission("void"),
                    sheet.getPermission("reassign"), sheet.getPermission("close"), sheet.getPermission("reopen"),
                    sheet.getGraceDays(), money(sheet.getPot()), money(sheet.getNoteThreshold()),
                    sheet.getEntryDate() == null ? null : sheet.getEntryDate().toString(),
                    sheet.gradeGraceOn("A", today), sheet.gradeGraceOn("B", today), sheet.gradeGraceOn("C", today),
                    money(sheet.gradeProofThresholdOn("A", today)), money(sheet.gradeProofThresholdOn("B", today)),
                    money(sheet.gradeProofThresholdOn("C", today)), settings.parent(), sheet.getFiscalStartMonth(),
                    money(sheet.getAlertThreshold()), Sheet.roundingName(sheet.settingOn(Sheet.ROUNDING, today)),
                    money(sheet.getReviewThreshold()), sheet.getEscalateAfter(), sheet.getReviewSla(), sheet.getProofKinds(), sheet.getDefaultGrade(),
                    money(sheet.gradeClerkLimit("A")), money(sheet.gradeClerkLimit("B")), money(sheet.gradeClerkLimit("C")),
                    sheet.getScoreMid(), sheet.getScoreHigh(), sheet.isScoreLog() ? "on" : null, sheet.getMaxOpen(), sheet.getPendingSla(), sheet.getPermission("today"),
                    settings.policyVersions().stream()
                            .map(v -> v.getFromDate() == null ? null : v.getFromDate().toString())
                            .collect(java.util.stream.Collectors.toList()));
        }

        private static String money(BigDecimal value) {
            return value == null ? null : value.setScale(2).toPlainString();
        }
    }

    /** One recorded value of a dated setting: its key, from-date and value (two decimals, whole days for terms, the mode's name for rounding; null: none). */
    public record DatedView(String key, String from, String value) {
        static DatedView of(SheetSetting s) {
            BigDecimal v = s.getValue();
            String text = v == null ? null
                    : s.getKey().equals(Sheet.ROUNDING) ? Sheet.roundingName(v)
                    : s.getKey().startsWith(Sheet.TERMS) || s.getKey().startsWith(Sheet.GRACE + "-") ? String.valueOf(v.intValue()) : v.setScale(2).toPlainString();
            return new DatedView(s.getKey(), s.getFromDate().toString(), text);
        }
    }

    private final AccessService service;
    private final net.officefloor.hq.app.grade.GradeService grades;

    public AccessController(AccessService service, net.officefloor.hq.app.grade.GradeService grades) {
        this.grades = grades;
        this.service = service;
    }

    @GetMapping("/roles")
    public List<RoleView> roles(@PathVariable String sheetId) {
        return service.roles(sheetId).stream().map(RoleView::of).toList();
    }

    @PostMapping("/roles")
    public RoleView setRole(@PathVariable String sheetId, @Valid @RequestBody RoleRequest request) {
        service.requireEditor(sheetId, request.user());
        return RoleView.of(service.setRole(sheetId, request.name(), request.role(), request.user()));
    }

    @GetMapping("/delegations")
    public List<DelegationView> delegations(@PathVariable String sheetId) {
        return service.delegations(sheetId).stream().map(DelegationView::of).toList();
    }

    @PostMapping("/delegations")
    public DelegationView delegate(@PathVariable String sheetId, @Valid @RequestBody DelegateRequest request) {
        service.requireEditor(sheetId, request.user());
        return DelegationView.of(service.delegate(sheetId, request.name(),
                SettingsRequest.date(request.from()), SettingsRequest.date(request.to()), request.user()));
    }

    /** A policy version line: number, from-date (null: in force always), key, value and the count of claims whose policy version it is. */
    public record PolicyVersionView(int number, String from, String key, String value, long claims) {
        static PolicyVersionView of(AccessService.PolicyVersionLine l) {
            return new PolicyVersionView(l.number(), l.from() == null ? null : l.from().toString(), l.key(),
                    l.value() == null ? "" : l.value(), l.claims());
        }
    }

    /** The sheet's policy versions, oldest first. */
    @GetMapping("/policy-versions")
    public List<PolicyVersionView> policyVersions(@PathVariable String sheetId) {
        return service.policyVersionLines(sheetId).stream().map(PolicyVersionView::of).toList();
    }

    @GetMapping("/settings")
    public SettingsView settings(@PathVariable String sheetId) {
        return SettingsView.of(service.settings(sheetId));
    }

    @PostMapping("/settings")
    public SettingsView save(@PathVariable String sheetId, @Valid @RequestBody SettingsRequest request) {
        service.requireEditor(sheetId, request.user());
        if (request.defaultGradeValue() != null) {
            grades.requireGrade(sheetId, request.defaultGradeValue());
        }
        return SettingsView.of(service.saveSettings(sheetId, request.dated(),
                request.policyDate() != null, request.policyDateValue(),
                request.periodNumberingFrom() != null, request.periodNumberingFromValue(),
                request.entryDate() != null, request.entryDateValue(),
                request.graceDays() != null, request.graceDaysValue(),
                request.escalateAfter() != null, request.escalateAfterValue(),
                request.reviewSla() != null, request.reviewSlaValue(),
                request.pendingSla() != null, request.pendingSlaValue(),
                request.maxOpen() != null, request.maxOpenValue(),
                request.scoreLog() != null, request.scoreLogValue(),
                request.scoreMid() != null, request.scoreMidValue(),
                request.scoreHigh() != null, request.scoreHighValue(),
                request.proofKinds() != null, request.proofKindsValue(),
                request.defaultGrade() != null, request.defaultGradeValue(),
                request.pot() != null, request.potValue(), request.fiscalStartMonthValue(),
                request.alertThreshold() != null, request.alertThresholdValue(), request.permissions(),
                request.parent() != null, request.parentValue(), request.user()));
    }
}
