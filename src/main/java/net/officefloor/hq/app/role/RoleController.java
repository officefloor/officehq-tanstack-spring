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
import java.math.RoundingMode;
import java.time.LocalDate;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.TreeMap;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetSetting;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class RoleController {

    /** A role given to a user name (no spaces, as it appears in audit records and test ids). */
    public record RoleRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) @Pattern(regexp = "\\s*\\S+\\s*") String userName,
            @NotBlank String role) {
    }

    /** The clerk limit as entered: 0.00 or more with up to two decimals; null for no limit. */
    public record ClerkLimitRequest(
            @NotBlank @Size(max = 200) String user,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value,
            LocalDate from) {
    }

    /** The floor as entered: 0.00 or more with up to two decimals; required. */
    public record FloorRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value,
            LocalDate from) {
    }

    /** The terms as entered: a whole number of days, 0 or more; required. */
    public record TermsRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull @Min(0) @Max(36500) Integer value,
            LocalDate from) {
    }

    /** A grade's terms as entered: a whole number of days, 0 or more, or null (blank) for the sheet's terms. */
    public record GradeTermsRequest(
            @NotBlank @Size(max = 200) String user,
            @Min(0) @Max(36500) Integer value,
            LocalDate from) {
    }

    /** A grade's grace as entered: a whole number of days, 0 or more, or null (blank) for none. */
    public record GradeGraceRequest(
            @NotBlank @Size(max = 200) String user,
            @Min(0) @Max(36500) Integer value,
            LocalDate from) {
    }

    /** The late percent as entered: 0.00 or more with up to two decimals; required. */
    public record LatePctRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal value,
            LocalDate from) {
    }

    /** The cap as entered: 0.00 or more with up to two decimals; null for no cap. */
    public record CapRequest(
            @NotBlank @Size(max = 200) String user,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value,
            LocalDate from) {
    }

    /** The proof threshold as entered: 0.00 or more with up to two decimals; null for none. */
    public record ProofThresholdRequest(
            @NotBlank @Size(max = 200) String user,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value,
            LocalDate from) {
    }

    /** The note threshold as entered: 0.00 or more with up to two decimals; null for none. */
    public record NoteThresholdRequest(
            @NotBlank @Size(max = 200) String user,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value,
            LocalDate from) {
    }

    /** The review threshold as entered: 0.00 or more with up to two decimals; null for none. */
    public record ReviewThresholdRequest(
            @NotBlank @Size(max = 200) String user,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value,
            LocalDate from) {
    }

    /** The rounding mode as entered: half-up or half-even, or blank (null) for none. */
    public record RoundingRequest(
            @NotBlank @Size(max = 200) String user,
            @Pattern(regexp = "half-up|half-even|") String value,
            LocalDate from) {
    }

    /** An action's roles as entered: a comma separated list of roles, or blank for the standing rule. */
    public record PermissionRequest(
            @NotBlank @Size(max = 200) String user,
            @Size(max = 200) String value) {
    }

    /** The policy date as entered: a date, or null (blank) for the sheet's today. */
    public record PolicyDateRequest(
            @NotBlank @Size(max = 200) String user,
            LocalDate value) {
    }

    /** The period-numbering from-date as entered: a date, or null (blank) for off. */
    public record PeriodNumberingFromRequest(
            @NotBlank @Size(max = 200) String user,
            LocalDate value) {
    }

    /** The entry date as entered: a date, or null (blank) for off. */
    public record EntryDateRequest(
            @NotBlank @Size(max = 200) String user,
            LocalDate value) {
    }

    /** The grace days as entered: a whole number of days, 0 or more, or null (blank) for off. */
    /** The fiscal year start month, 1 to 12. */
    public record FiscalStartMonthRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull @Min(1) @Max(12) Integer value) {
    }

    /** The escalation gap as entered: a whole number of days, 0 or more, or null (blank) for off. */
    public record EscalateAfterRequest(
            @NotBlank @Size(max = 200) String user,
            @Min(0) @Max(36500) Integer value) {
    }

    /** The review SLA as entered: a whole number of days, 0 or more, or null (blank) for none. */
    public record ReviewSlaRequest(
            @NotBlank @Size(max = 200) String user,
            @Min(0) @Max(36500) Integer value) {
    }

    /** The pending SLA as entered: a whole number of days, 0 or more, or null (blank) for none. */
    public record PendingSlaRequest(
            @NotBlank @Size(max = 200) String user,
            @Min(0) @Max(36500) Integer value) {
    }

    /** The maximum of open claims per person as entered: a whole number, or null (blank) for none. */
    public record MaxOpenRequest(
            @NotBlank @Size(max = 200) String user,
            @Min(0) @Max(1000000) Integer value) {
    }

    /** A score threshold as entered: a whole number, or null (blank) for none. */
    public record ScoreThresholdRequest(
            @NotBlank @Size(max = 200) String user,
            @Min(-1000000000) @Max(1000000000) Integer value) {
    }

    /** The score log switch as entered: "on", or blank (null) for off. */
    public record ScoreLogRequest(
            @NotBlank @Size(max = 200) String user,
            @jakarta.validation.constraints.Pattern(regexp = "on|") String value) {
    }

    public record GraceDaysRequest(
            @NotBlank @Size(max = 200) String user,
            @Min(0) @Max(36500) Integer value) {
    }

    /** The pot as entered: 0.00 or more with up to two decimals; null (blank) for none. */
    public record PotRequest(
            @NotBlank @Size(max = 200) String user,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value) {
    }

    /** The alert threshold as entered: 0.00 or more with up to two decimals; null (blank) for off. */
    public record AlertThresholdRequest(
            @NotBlank @Size(max = 200) String user,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value) {
    }

    /** The proof kinds as entered: comma separated receipt and photo; null (blank) for none. */
    public record ProofKindsRequest(
            @NotBlank @Size(max = 200) String user,
            @Size(max = 200) String value) {
    }

    /** The default grade as entered: one of the grades; null (blank) for A. */
    public record DefaultGradeRequest(
            @NotBlank @Size(max = 200) String user,
            @Size(max = 200) String value) {
    }

    /** The parent sheet id as entered; null (blank) for none. */
    public record ParentRequest(
            @NotBlank @Size(max = 200) String user,
            @Size(max = 200) String value) {
    }

    /** A delegation of the steward role as entered: a user name, a from-date (blank: the sheet's
     *  today) and a to-date (blank: the from-date), inclusive. */
    public record DelegateRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) @Pattern(regexp = "\\s*\\S+\\s*") String userName,
            LocalDate from,
            LocalDate to) {
    }

    public record DelegationView(long id, String user, String steward, LocalDate from, LocalDate to) {
        static DelegationView of(Delegation d) {
            return new DelegationView(d.getId(), d.getUserName(), d.getSteward(), d.getFrom(), d.getTo());
        }
    }

    public record RoleView(String user, String role) {
        static RoleView of(SheetRole r) {
            return new RoleView(r.getUserName(), r.getRole().code());
        }
    }

    /** The sheet's settings: {@code clerkLimit} with two decimals, or null for no limit;
     *  {@code floor} with two decimals; {@code terms} in days; {@code latePct} with two decimals;
     *  {@code policyDate} as set, or null when blank (the sheet's today applies);
     *  {@code periodNumberingFrom} as set, or null when blank (period numbering is off);
     *  {@code gradeTerms} each grade's own terms in days, or null when it uses the sheet's terms;
     *  {@code cap} with two decimals, or null for no cap — each in force on the sheet's today;
     *  {@code proofThreshold} with two decimals, or null for none;
     *  {@code dated} every value recorded for each dated key, by from-date ascending;
     *  {@code permissions} each action's roles (comma separated), blank for the standing rule;
     *  {@code graceDays} in days, or null when blank (auto close is off);
     *  {@code noteThreshold} with two decimals, or null for none;
     *  {@code entryDate} as set, or null when blank (off: new claims take the sheet's today);
     *  {@code gradeGrace} each grade's grace days, or null for none;
     *  {@code gradeProofThreshold} each grade's proof threshold with two decimals, or null for none;
     *  {@code pot} with two decimals, or null for none;
     *  {@code parent} the parent sheet's id, or null for none;
     *  {@code fiscalStartMonth} the fiscal year start month, 1 to 12;
     *  {@code alertThreshold} with two decimals, or null when off;
     *  {@code rounding} the rounding mode in force (half-up or half-even), or null for none;
     *  {@code reviewThreshold} with two decimals, or null for none;
     *  {@code escalateAfter} the escalation gap in days, or null when blank (off);
     *  {@code reviewSla} the review SLA in days, or null when blank (none);
     *  {@code proofKinds} the proof kinds (comma separated), or null for none;
     *  {@code defaultGrade} the default grade, or null when blank (A);
     *  {@code gradeClerkLimit} each grade's clerk limit with two decimals, or null for none;
     *  {@code scoreMid} the mid score threshold, or null when blank;
     *  {@code scoreHigh} the high score threshold, or null when blank;
     *  {@code scoreLog} "on" while the score log switch is on, else null (blank);
     *  {@code maxOpen} the most OPEN or PENDING claims a person may hold, or null when blank (none);
     *  {@code pendingSla} the pending SLA in days, or null when blank (none);
     *  {@code policyVersion} the current policy version's number (0 before any);
     *  {@code policyVersions} each policy version's from-date in number order (null: counts always). */
    public record SettingsView(String clerkLimit, List<RoleView> roles, String floor, int terms, String latePct,
            LocalDate policyDate, LocalDate periodNumberingFrom, Map<String, Integer> gradeTerms, String cap,
            Map<String, List<DatedValue>> dated, String proofThreshold, Map<String, String> permissions,
            Integer graceDays, String noteThreshold, LocalDate entryDate, Map<String, Integer> gradeGrace,
            Map<String, String> gradeProofThreshold, String pot, String parent, int fiscalStartMonth,
            String alertThreshold, String rounding, String reviewThreshold, Integer escalateAfter,
            Integer reviewSla, String proofKinds, String defaultGrade, Map<String, String> gradeClerkLimit,
            Integer scoreMid, Integer scoreHigh, String scoreLog, Integer maxOpen, Integer pendingSla,
            int policyVersion, List<LocalDate> policyVersions) {
    }

    /** A dated setting's value from its from-date: two decimals for money and percents, whole days
     *  for terms, or null for blank. */
    public record DatedValue(LocalDate from, String value) {
    }

    /** The grades a person can hold. */
    private static final List<String> GRADES = List.of("A", "B", "C");

    private final RoleService service;
    private final AsOf asOf;
    private final HistoryService history;

    public RoleController(RoleService service, AsOf asOf, HistoryService history) {
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    @GetMapping("/settings")
    public SettingsView settings(@PathVariable String sheetId) {
        String id = sheetId.trim();
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            return settingsAsOf(id, day);
        }
        BigDecimal limit = service.clerkLimit(id);
        BigDecimal cap = service.cap(id);
        BigDecimal proofThreshold = service.proofThreshold(id);
        BigDecimal noteThreshold = service.noteThreshold(id);
        return new SettingsView(limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                service.list(id).stream().map(RoleView::of).toList(),
                service.floor(id).setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                service.terms(id),
                service.latePct(id).setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                service.policyDate(id),
                service.periodNumberingFrom(id),
                gradeTerms(id),
                cap == null ? null : cap.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                dated(id),
                proofThreshold == null ? null : proofThreshold.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                permissions(id),
                service.graceDays(id),
                noteThreshold == null ? null : noteThreshold.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                service.entryDate(id),
                gradeGrace(id),
                gradeProofThreshold(id),
                money(service.pot(id)),
                service.parent(id),
                service.fiscalStartMonth(id),
                money(service.alertThreshold(id)),
                shown(service.rounding(id)),
                money(service.reviewThreshold(id)),
                service.escalateAfter(id),
                service.reviewSla(id),
                service.proofKinds(id),
                service.defaultGrade(id),
                gradeClerkLimit(id),
                service.scoreMid(id),
                service.scoreHigh(id),
                service.scoreLog(id) ? "on" : null,
                service.maxOpen(id),
                service.pendingSla(id),
                service.policyVersion(id),
                service.policyVersions(id));
    }

    /** The sheet's settings as they stood at the end of {@code day}, each in force on that day. */
    private SettingsView settingsAsOf(String sheetId, LocalDate day) {
        Sheet s = history.sheetOrStartAsOf(sheetId, day);
        BigDecimal limit = s.getClerkLimit();
        BigDecimal cap = s.getCap();
        BigDecimal proofThreshold = s.getProofThreshold();
        BigDecimal noteThreshold = s.getNoteThreshold();
        Map<String, String> matrix = new LinkedHashMap<>();
        Map<Permission, String> set = new java.util.EnumMap<>(Permission.class);
        for (Permission p : Permission.values()) {
            set.put(p, "");
        }
        for (SheetPermission sp : history.listAsOf(sheetId, SheetPermission.class, day)) {
            Permission.parse(sp.getAction()).ifPresent(p -> set.put(p, sp.getRoles()));
        }
        set.forEach((action, roles) -> matrix.put(action.code(), roles));
        Map<String, Integer> gradeTerms = new LinkedHashMap<>();
        for (String grade : GRADES) {
            gradeTerms.put(grade, s.gradeTermsOn(grade, day));
        }
        Map<String, Integer> gradeGrace = new LinkedHashMap<>();
        for (String grade : GRADES) {
            gradeGrace.put(grade, s.gradeGraceOn(grade, day));
        }
        Map<String, String> gradeProof = new LinkedHashMap<>();
        for (String grade : GRADES) {
            gradeProof.put(grade, money(s.gradeProofThresholdOn(grade, day)));
        }
        Map<String, String> gradeClerk = new LinkedHashMap<>();
        for (String grade : GRADES) {
            gradeClerk.put(grade, money(s.gradeClerkLimitOn(grade, day)));
        }
        return new SettingsView(limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                history.listAsOf(sheetId, SheetRole.class, day).stream()
                        .sorted(Comparator.comparing(SheetRole::getUserName)).map(RoleView::of).toList(),
                s.floorOn(day).setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                s.termsOn(day),
                s.latePctOn(day).setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                s.getPolicyDate(),
                s.getPeriodNumberingFrom(),
                gradeTerms,
                cap == null ? null : cap.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                dated(List.copyOf(s.getSettings())),
                proofThreshold == null ? null : proofThreshold.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                matrix,
                s.getGraceDays(),
                noteThreshold == null ? null : noteThreshold.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                s.getEntryDate(),
                gradeGrace,
                gradeProof,
                money(s.getPot()),
                // The parent is not dated: it shows as it is now.
                service.parent(sheetId),
                s.getFiscalStartMonth(),
                money(s.getAlertThreshold()),
                shown(s.roundingModeOn(day)),
                money(s.reviewThresholdOn(day)),
                s.getEscalateAfter(),
                s.getReviewSla(),
                s.getProofKinds(),
                s.getDefaultGrade(),
                gradeClerk,
                s.getScoreMid(),
                s.getScoreHigh(),
                s.isScoreLog() ? "on" : null,
                s.getMaxOpen(),
                s.getPendingSla(),
                s.policyVersion(),
                s.policyVersionFromDates());
    }

    private Map<String, String> permissions(String sheetId) {
        Map<String, String> matrix = new LinkedHashMap<>();
        service.permissions(sheetId).forEach((action, roles) -> matrix.put(action.code(), roles));
        return matrix;
    }

    private Map<String, List<DatedValue>> dated(String sheetId) {
        return dated(service.dated(sheetId));
    }

    private static Map<String, List<DatedValue>> dated(List<SheetSetting> settings) {
        Map<String, List<DatedValue>> dated = new TreeMap<>();
        for (SheetSetting s : settings) {
            boolean days = s.getKey().startsWith(Sheet.TERMS) || s.getKey().startsWith(Sheet.GRACE + "-");
            String value = s.getValue() == null ? null
                    : s.getKey().equals(Sheet.ROUNDING) ? shown(Sheet.Rounding.ofCode(s.getValue()))
                    : days ? Integer.toString(s.getValue().intValue())
                    : s.getValue().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
            dated.computeIfAbsent(s.getKey(), k -> new ArrayList<>()).add(new DatedValue(s.getFrom(), value));
        }
        dated.values().forEach(l -> l.sort(Comparator.comparing(DatedValue::from)));
        return dated;
    }

    private Map<String, Integer> gradeTerms(String sheetId) {
        Map<String, Integer> terms = new LinkedHashMap<>();
        for (String grade : GRADES) {
            terms.put(grade, service.gradeTerms(sheetId, grade));
        }
        return terms;
    }

    private Map<String, Integer> gradeGrace(String sheetId) {
        Map<String, Integer> grace = new LinkedHashMap<>();
        for (String grade : GRADES) {
            grace.put(grade, service.gradeGrace(sheetId, grade));
        }
        return grace;
    }

    private Map<String, String> gradeProofThreshold(String sheetId) {
        Map<String, String> thresholds = new LinkedHashMap<>();
        for (String grade : GRADES) {
            thresholds.put(grade, money(service.gradeProofThreshold(sheetId, grade)));
        }
        return thresholds;
    }

    private Map<String, String> gradeClerkLimit(String sheetId) {
        Map<String, String> limits = new LinkedHashMap<>();
        for (String grade : GRADES) {
            limits.put(grade, money(service.gradeClerkLimit(sheetId, grade)));
        }
        return limits;
    }

    private static String shown(Sheet.Rounding rounding) {
        return rounding == null ? null : rounding.shown();
    }

    private static String money(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    @PostMapping("/roles")
    public RoleView setRole(@PathVariable String sheetId, @Valid @RequestBody RoleRequest request) {
        return RoleView.of(service.setRole(sheetId.trim(), request.user().trim(), request.userName().trim(),
                request.role()));
    }

    @GetMapping("/delegations")
    public List<DelegationView> delegations(@PathVariable String sheetId) {
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            return history.listAsOf(sheetId.trim(), Delegation.class, day).stream()
                    .sorted(Comparator.comparing(Delegation::getId)).map(DelegationView::of).toList();
        }
        return service.delegations(sheetId.trim()).stream().map(DelegationView::of).toList();
    }

    @PostMapping("/delegations")
    public DelegationView delegate(@PathVariable String sheetId, @Valid @RequestBody DelegateRequest request) {
        return DelegationView.of(service.delegate(sheetId.trim(), request.user().trim(), request.userName().trim(),
                request.from(), request.to()));
    }

    @PostMapping("/settings/clerk-limit")
    public SettingsView setClerkLimit(@PathVariable String sheetId, @Valid @RequestBody ClerkLimitRequest request) {
        service.setClerkLimit(sheetId.trim(), request.user().trim(), request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/clerk-limit/{grade}")
    public SettingsView setGradeClerkLimit(@PathVariable String sheetId, @PathVariable String grade,
            @Valid @RequestBody ClerkLimitRequest request) {
        if (!GRADES.contains(grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such grade");
        }
        service.setGradeClerkLimit(sheetId.trim(), request.user().trim(), grade, request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/floor")
    public SettingsView setFloor(@PathVariable String sheetId, @Valid @RequestBody FloorRequest request) {
        service.setFloor(sheetId.trim(), request.user().trim(), request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/terms")
    public SettingsView setTerms(@PathVariable String sheetId, @Valid @RequestBody TermsRequest request) {
        service.setTerms(sheetId.trim(), request.user().trim(), request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/terms/{grade}")
    public SettingsView setGradeTerms(@PathVariable String sheetId, @PathVariable String grade,
            @Valid @RequestBody GradeTermsRequest request) {
        if (!GRADES.contains(grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such grade");
        }
        service.setGradeTerms(sheetId.trim(), request.user().trim(), grade, request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/grace/{grade}")
    public SettingsView setGradeGrace(@PathVariable String sheetId, @PathVariable String grade,
            @Valid @RequestBody GradeGraceRequest request) {
        if (!GRADES.contains(grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such grade");
        }
        service.setGradeGrace(sheetId.trim(), request.user().trim(), grade, request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/late-pct")
    public SettingsView setLatePct(@PathVariable String sheetId, @Valid @RequestBody LatePctRequest request) {
        service.setLatePct(sheetId.trim(), request.user().trim(), request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/cap")
    public SettingsView setCap(@PathVariable String sheetId, @Valid @RequestBody CapRequest request) {
        service.setCap(sheetId.trim(), request.user().trim(), request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/proof-threshold")
    public SettingsView setProofThreshold(@PathVariable String sheetId,
            @Valid @RequestBody ProofThresholdRequest request) {
        service.setProofThreshold(sheetId.trim(), request.user().trim(), request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/proof-threshold/{grade}")
    public SettingsView setGradeProofThreshold(@PathVariable String sheetId, @PathVariable String grade,
            @Valid @RequestBody ProofThresholdRequest request) {
        if (!GRADES.contains(grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such grade");
        }
        service.setGradeProofThreshold(sheetId.trim(), request.user().trim(), grade, request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/note-threshold")
    public SettingsView setNoteThreshold(@PathVariable String sheetId,
            @Valid @RequestBody NoteThresholdRequest request) {
        service.setNoteThreshold(sheetId.trim(), request.user().trim(), request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/review-threshold")
    public SettingsView setReviewThreshold(@PathVariable String sheetId,
            @Valid @RequestBody ReviewThresholdRequest request) {
        service.setReviewThreshold(sheetId.trim(), request.user().trim(), request.value(), request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/rounding")
    public SettingsView setRounding(@PathVariable String sheetId, @Valid @RequestBody RoundingRequest request) {
        Sheet.Rounding rounding = request.value() == null || request.value().isBlank() ? null
                : Sheet.Rounding.parse(request.value().trim())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such rounding mode"));
        service.setRounding(sheetId.trim(), request.user().trim(), rounding, request.from());
        return settings(sheetId);
    }

    @PostMapping("/settings/perm/{action}")
    public SettingsView setPermission(@PathVariable String sheetId, @PathVariable String action,
            @Valid @RequestBody PermissionRequest request) {
        Permission permission = Permission.parse(action)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such action"));
        service.setPermission(sheetId.trim(), request.user().trim(), permission, request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/policy-date")
    public SettingsView setPolicyDate(@PathVariable String sheetId, @Valid @RequestBody PolicyDateRequest request) {
        service.setPolicyDate(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/period-numbering-from")
    public SettingsView setPeriodNumberingFrom(@PathVariable String sheetId,
            @Valid @RequestBody PeriodNumberingFromRequest request) {
        service.setPeriodNumberingFrom(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/entry-date")
    public SettingsView setEntryDate(@PathVariable String sheetId, @Valid @RequestBody EntryDateRequest request) {
        service.setEntryDate(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/escalate-after")
    public SettingsView setEscalateAfter(@PathVariable String sheetId,
            @Valid @RequestBody EscalateAfterRequest request) {
        service.setEscalateAfter(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/review-sla")
    public SettingsView setReviewSla(@PathVariable String sheetId, @Valid @RequestBody ReviewSlaRequest request) {
        service.setReviewSla(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/pending-sla")
    public SettingsView setPendingSla(@PathVariable String sheetId, @Valid @RequestBody PendingSlaRequest request) {
        service.setPendingSla(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/max-open")
    public SettingsView setMaxOpen(@PathVariable String sheetId, @Valid @RequestBody MaxOpenRequest request) {
        service.setMaxOpen(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/score-mid")
    public SettingsView setScoreMid(@PathVariable String sheetId, @Valid @RequestBody ScoreThresholdRequest request) {
        service.setScoreMid(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/score-high")
    public SettingsView setScoreHigh(@PathVariable String sheetId, @Valid @RequestBody ScoreThresholdRequest request) {
        service.setScoreHigh(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/score-log")
    public SettingsView setScoreLog(@PathVariable String sheetId, @Valid @RequestBody ScoreLogRequest request) {
        service.setScoreLog(sheetId.trim(), request.user().trim(),
                request.value() != null && !request.value().isEmpty());
        return settings(sheetId);
    }

    @PostMapping("/settings/grace-days")
    public SettingsView setGraceDays(@PathVariable String sheetId, @Valid @RequestBody GraceDaysRequest request) {
        service.setGraceDays(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/fiscal-start-month")
    public SettingsView setFiscalStartMonth(@PathVariable String sheetId,
            @Valid @RequestBody FiscalStartMonthRequest request) {
        service.setFiscalStartMonth(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/pot")
    public SettingsView setPot(@PathVariable String sheetId, @Valid @RequestBody PotRequest request) {
        service.setPot(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/alert-threshold")
    public SettingsView setAlertThreshold(@PathVariable String sheetId,
            @Valid @RequestBody AlertThresholdRequest request) {
        service.setAlertThreshold(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/proof-kinds")
    public SettingsView setProofKinds(@PathVariable String sheetId, @Valid @RequestBody ProofKindsRequest request) {
        service.setProofKinds(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/default-grade")
    public SettingsView setDefaultGrade(@PathVariable String sheetId, @Valid @RequestBody DefaultGradeRequest request) {
        service.setDefaultGrade(sheetId.trim(), request.user().trim(), request.value());
        return settings(sheetId);
    }

    @PostMapping("/settings/parent")
    public SettingsView setParent(@PathVariable String sheetId, @Valid @RequestBody ParentRequest request) {
        String value = request.value() == null || request.value().isBlank() ? null : request.value().trim();
        service.setParent(sheetId.trim(), request.user().trim(), value);
        return settings(sheetId);
    }

    /** Two users giving the same name its first role at once: the loser is refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void conflict() {
    }
}
