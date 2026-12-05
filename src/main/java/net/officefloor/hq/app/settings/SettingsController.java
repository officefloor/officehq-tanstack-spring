package net.officefloor.hq.app.settings;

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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.sheet.DatedSetting;
import net.officefloor.hq.app.sheet.Sheet;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** A sheet's settings: roles, the clerk limit, the floor, the terms and the late percent. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
@Validated
public class SettingsController {

    /** A role as the screen shows it. */
    public record RoleView(String user, String role) {
        static RoleView of(SheetRole r) {
            return new RoleView(r.getUserName(), r.getRole().value());
        }
    }

    /** A role as the form submits it: clerk, steward or viewer. */
    public record RoleRequest(@NotBlank String role) {
    }

    /** The sheet's settings; clerkLimit carries two decimals, null for no limit; floor carries two
     *  decimals; terms is the days after a claim's date it is due by; latePct carries two decimals;
     *  policyDate is yyyy-MM-dd, null when blank (the sheet's today); periodNumberingFrom is
     *  yyyy-MM-dd, null when blank (off); gradeTerms is, by grade (A, B, C), the terms in force for
     *  that grade: its own, else the sheet's; cap carries two decimals, null for none. Each is the value
     *  in force on the sheet's today. dated is every dated value recorded, by key, each from its
     *  from-date (null: the beginning of time), ordered by from-date. proofThreshold carries two decimals,
     *  null for none. permissions is, by action (open, settle, void, reassign, close, reopen), the
     *  roles that may take it as a comma separated list; blank for the standing rule. graceDays is the
     *  sheet's grace days, null when off. noteThreshold carries two decimals, null for none. entryDate is
     *  yyyy-MM-dd, null when blank (off: a new claim's date defaults to the sheet's today). gradeGrace is,
     *  by grade (A, B, C), the grace days in force for that grade, null for none. gradeProofThreshold is,
     *  by grade (A, B, C), the grade's own proof threshold in force (two decimals), null for none. pot carries
     *  two decimals, null for none; not dated. parent is the id of the parent sheet, null for none; not dated. fiscalStartMonth is the month (1 to 12) the
     *  sheet's fiscal year starts in, 1 unless set; not dated. alertThreshold carries two decimals, null for off; not dated.
     *  rounding is the rounding mode in force (half-up or half-even), null for none. reviewThreshold carries
     *  two decimals, null for none (dated, key review-threshold). escalateAfter is the escalation gap in
     *  days, null when off; not dated. reviewSla is the review SLA in days, null for none; not dated.
     *  proofKinds is the sheet's proof kinds as a comma separated list (receipt, photo), null for none; not dated.
     *  defaultGrade is the sheet's default grade (A, B or C), null when blank (A); not dated.
     *  gradeClerkLimit is, by grade (A, B, C), the grade's own clerk limit in force (two decimals), null for none
     *  (the sheet's applies). scoreMid and scoreHigh are the score thresholds (whole numbers), null when
     *  blank; not dated. scoreLog is "on" while the score log is on, null when blank; not dated.
     *  maxOpen is the most OPEN or PENDING claims a person may have, null for none; not dated.
     *  pendingSla is the pending SLA in days, null for none; not dated. */
    public record SettingsView(String clerkLimit, String floor, int terms, String latePct, String policyDate,
            String periodNumberingFrom, Map<String, Integer> gradeTerms, String cap,
            Map<String, List<DatedView>> dated, String proofThreshold, Map<String, String> permissions,
            Integer graceDays, String noteThreshold, String entryDate, Map<String, Integer> gradeGrace,
            Map<String, String> gradeProofThreshold, String pot, String parent, int fiscalStartMonth,
            String alertThreshold, String rounding, String reviewThreshold, Integer escalateAfter,
            Integer reviewSla, String proofKinds, String defaultGrade, Map<String, String> gradeClerkLimit,
            Integer scoreMid, Integer scoreHigh, String scoreLog, Integer maxOpen, Integer pendingSla,
            int policyVersion, List<PolicyVersionView> policyVersions) {
    }

    /** A policy version: its number, the setting changed, the from-date it counts from (null: always) and the value set. */
    public record PolicyVersionView(int number, String key, String from, String value) {
    }

    /** A dated setting's value (null: none) from its from-date (yyyy-MM-dd; null: the beginning of time). */
    public record DatedView(String from, String value) {
    }

    /**
     * Settings as the form submits them: a clerk limit (0.00 or more, up to two decimals), or null for
     * none — left as it is when keepClerkLimit is true; and a floor (0.00 or more, up to two decimals),
     * left as it is when null; and terms (whole days, 0 or more), left as they are when null; and a
     * late percent (0.00 or more, up to two decimals), left as it is when null; and a policy date
     * (yyyy-MM-dd), or null for blank — changed only when changePolicyDate is true; and a period
     * numbering from-date (yyyy-MM-dd), or null for blank (off) — changed only when
     * changePeriodNumberingFrom is true; and gradeTerms, the terms (whole days, 0 or more) to set
     * for a grade (A, B or C), by grade — a grade not given is left as it is; and a cap (0.00 or
     * more, up to two decimals), or null for none — changed only when changeCap is true; and a proof
     * threshold (0.00 or more, up to two decimals), or null for none — changed only when
     * changeProofThreshold is true. from gives, by key (clerk-limit, floor, terms, terms-A, terms-B,
     * terms-C, late-pct, cap, proof-threshold), the date a dated
     * setting saved is recorded from; a key not given is recorded from the sheet's today. permissions
     * gives, by action (open, settle, void, reassign, close, reopen), the roles that may take it as a
     * comma separated list of clerk and steward (blank: the standing rule); an action not given is
     * left as it is. Permissions are not dated. graceDays (whole days, 0 or more), or null for off —
     * changed only when changeGraceDays is true; not dated. noteThreshold (0.00 or more, up to two
     * decimals), or null for none — changed only when changeNoteThreshold is true; dated (key note-threshold).
     * entryDate (yyyy-MM-dd), or null for blank (off) — changed only when changeEntryDate is true; not dated.
     * gradeGrace gives, by grade (A, B, C), the grace days (whole days, 0 or more) to set, null for none —
     * a grade not given is left as it is; dated (keys grace-A, grace-B, grace-C). gradeProofThreshold gives,
     * by grade (A, B, C), the grade's own proof threshold (0.00 or more, up to two decimals), null for none —
     * a grade not given is left as it is; dated (keys proof-threshold-A, proof-threshold-B, proof-threshold-C).
     * pot (0.00 or more, up to two decimals), or null for none — changed only when changePot is true; not dated.
     * parent (a sheet id), or null for none — changed only when changeParent is true; not dated.
     * fiscalStartMonth (1 to 12; anything else refused) — changed only when changeFiscalStartMonth is true; not dated.
     * alertThreshold (0.00 or more, up to two decimals), or null for off — changed only when changeAlertThreshold is true; not dated.
     * rounding (half-up or half-even; anything else refused), or null/blank for none — changed only when
     * changeRounding is true; dated (key rounding).
     * escalateAfter (whole days, 0 or more), or null for off — changed only when changeEscalateAfter is true; not dated.
     * reviewSla (whole days, 0 or more), or null for none — changed only when changeReviewSla is true; not dated.
     * proofKinds, a comma separated list of receipt and photo, or null/blank for none — changed only when
     * changeProofKinds is true; not dated.
     * defaultGrade (A, B or C; anything else refused), or null/blank for A — changed only when
     * changeDefaultGrade is true; not dated.
     * gradeClerkLimit gives, by grade (A, B, C), the grade's own clerk limit (0.00 or more, up to two decimals),
     * null for none — a grade not given is left as it is; dated (keys clerk-limit-A, clerk-limit-B, clerk-limit-C).
     * scoreMid and scoreHigh (whole numbers), or null for blank — each changed only when changeScoreMid /
     * changeScoreHigh is true; not dated.
     * maxOpen (a whole number, 0 or more), or null for none — changed only when changeMaxOpen is true; not dated.
     * pendingSla (whole days, 0 or more), or null for none — changed only when changePendingSla is true; not dated.
     */
    public record SettingsRequest(@DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal clerkLimit,
            boolean keepClerkLimit,
            @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal floor,
            @Min(0) @Max(36500) Integer terms,
            Map<String, @Min(0) @Max(36500) Integer> gradeTerms,
            @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal latePct,
            LocalDate policyDate, boolean changePolicyDate,
            LocalDate periodNumberingFrom, boolean changePeriodNumberingFrom,
            @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal cap, boolean changeCap,
            Map<String, LocalDate> from,
            @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal proofThreshold,
            boolean changeProofThreshold,
            Map<String, @Size(max = 40) String> permissions,
            @Min(0) @Max(36500) Integer graceDays, boolean changeGraceDays,
            @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal noteThreshold,
            boolean changeNoteThreshold,
            LocalDate entryDate, boolean changeEntryDate,
            Map<String, @Min(0) @Max(36500) Integer> gradeGrace,
            Map<String, @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal> gradeProofThreshold,
            @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal pot, boolean changePot,
            @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]*") String parent, boolean changeParent,
            @Min(1) @Max(12) Integer fiscalStartMonth, boolean changeFiscalStartMonth,
            @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal alertThreshold,
            boolean changeAlertThreshold,
            @Size(max = 40) String rounding, boolean changeRounding,
            @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal reviewThreshold,
            boolean changeReviewThreshold,
            @Min(0) @Max(36500) Integer escalateAfter, boolean changeEscalateAfter,
            @Min(0) @Max(36500) Integer reviewSla, boolean changeReviewSla,
            @Size(max = 200) String proofKinds, boolean changeProofKinds,
            @Size(max = 10) String defaultGrade, boolean changeDefaultGrade,
            Map<String, @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal> gradeClerkLimit,
            @Min(-1000000000) @Max(1000000000) Integer scoreMid, boolean changeScoreMid,
            @Min(-1000000000) @Max(1000000000) Integer scoreHigh, boolean changeScoreHigh,
            @Size(max = 10) String scoreLog, boolean changeScoreLog,
            @Min(0) @Max(1000000) Integer maxOpen, boolean changeMaxOpen,
            @Min(0) @Max(36500) Integer pendingSla, boolean changePendingSla) {
    }

    private final SettingsService service;

    public SettingsController(SettingsService service) {
        this.service = service;
    }

    @GetMapping("/roles")
    public List<RoleView> roles(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return service.roles(sheetId, userOf(user)).stream().map(RoleView::of).toList();
    }

    /** Assign a role (clerk, steward, viewer or restricted) to a user name; any other role is refused (400). */
    @PutMapping("/roles/{name}")
    public RoleView setRole(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable @NotBlank @Size(max = 200) String name,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid @NotNull RoleRequest request) {
        Role role = Role.parse(request.role().trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "A role is clerk, steward, viewer or restricted"));
        return RoleView.of(service.setRole(sheetId, userOf(user), name.trim(), role));
    }

    @GetMapping("/settings")
    public SettingsView settings(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        String u = userOf(user);
        return view(service.sheet(sheetId, u));
    }

    @PutMapping("/settings")
    public SettingsView save(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid @NotNull SettingsRequest request) {
        String u = userOf(user);
        Map<String, Integer> gradeTerms = request.gradeTerms() == null ? Map.of() : request.gradeTerms();
        for (String grade : gradeTerms.keySet()) {
            if (!SettingsService.GRADES.contains(grade)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A grade is A, B or C");
            }
        }
        Map<String, Integer> gradeGrace = request.gradeGrace() == null ? Map.of() : request.gradeGrace();
        for (String grade : gradeGrace.keySet()) {
            if (!SettingsService.GRADES.contains(grade)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A grade is A, B or C");
            }
        }
        Map<String, BigDecimal> gradeProofThreshold = request.gradeProofThreshold() == null ? Map.of()
                : request.gradeProofThreshold();
        for (String grade : gradeProofThreshold.keySet()) {
            if (!SettingsService.GRADES.contains(grade)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A grade is A, B or C");
            }
        }
        Map<String, BigDecimal> gradeClerkLimit = request.gradeClerkLimit() == null ? Map.of()
                : request.gradeClerkLimit();
        for (String grade : gradeClerkLimit.keySet()) {
            if (!SettingsService.GRADES.contains(grade)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A grade is A, B or C");
            }
        }
        Map<String, LocalDate> from = request.from() == null ? Map.of() : request.from();
        for (String key : from.keySet()) {
            if (!SettingsService.DATED_KEYS.contains(key)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a dated setting: " + key);
            }
        }
        Map<String, String> permissions = request.permissions() == null ? Map.of() : request.permissions();
        for (Map.Entry<String, String> e : permissions.entrySet()) {
            if (!SettingsService.PERMISSIONS.containsKey(e.getKey())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not an action: " + e.getKey());
            }
            SettingsService.parseRoles(e.getValue());
        }
        Sheet saved = service.save(sheetId, u, !request.keepClerkLimit(), request.clerkLimit(), request.floor(),
                request.terms(), gradeTerms, request.latePct(), request.changePolicyDate(), request.policyDate(),
                request.changePeriodNumberingFrom(), request.periodNumberingFrom(), request.changeCap(), request.cap(),
                request.changeProofThreshold(), request.proofThreshold(), from, request.changeGraceDays(),
                request.graceDays(), request.changeNoteThreshold(), request.noteThreshold(), request.changeEntryDate(),
                request.entryDate(), gradeGrace, gradeProofThreshold, request.changePot(), request.pot(),
                request.changeParent(), request.parent(), request.changeFiscalStartMonth(),
                request.fiscalStartMonth(), request.changeAlertThreshold(), request.alertThreshold(),
                request.changeRounding(), request.rounding(), request.changeReviewThreshold(),
                request.reviewThreshold(), request.changeEscalateAfter(), request.escalateAfter(),
                request.changeReviewSla(), request.reviewSla(), request.changeProofKinds(), request.proofKinds(),
                request.changeDefaultGrade(), request.defaultGrade(), gradeClerkLimit,
                request.changeScoreMid(), request.scoreMid(), request.changeScoreHigh(), request.scoreHigh(),
                request.changeScoreLog(), request.scoreLog());
        if (request.changeMaxOpen()) {
            saved = service.setMaxOpen(sheetId, u, request.maxOpen());
        }
        if (request.changePendingSla()) {
            saved = service.setPendingSla(sheetId, u, request.pendingSla());
        }
        if (!permissions.isEmpty()) {
            saved = service.savePermissions(sheetId, u, permissions);
        }
        return view(saved);
    }

    private static SettingsView view(Sheet s) {
        Map<String, Integer> gradeTerms = new LinkedHashMap<>();
        for (String grade : SettingsService.GRADES) {
            gradeTerms.put(grade, s.termsFor(grade, s.getToday()));
        }
        Map<String, Integer> gradeGrace = new LinkedHashMap<>();
        for (String grade : SettingsService.GRADES) {
            gradeGrace.put(grade, s.graceFor(grade, s.getToday()));
        }
        Map<String, String> gradeProofThreshold = new LinkedHashMap<>();
        for (String grade : SettingsService.GRADES) {
            BigDecimal t = s.gradeProofThresholdOn(grade, s.getToday());
            gradeProofThreshold.put(grade, t == null ? null : t.toPlainString());
        }
        Map<String, String> gradeClerkLimit = new LinkedHashMap<>();
        for (String grade : SettingsService.GRADES) {
            BigDecimal l = s.getGradeClerkLimit(grade);
            gradeClerkLimit.put(grade, l == null ? null : l.toPlainString());
        }
        BigDecimal limit = s.getClerkLimit();
        LocalDate policyDate = s.getPolicyDate();
        LocalDate periodNumberingFrom = s.getPeriodNumberingFrom();
        BigDecimal cap = s.getCap();
        BigDecimal proofThreshold = s.getProofThreshold();
        BigDecimal noteThreshold = s.getNoteThreshold();
        LocalDate entryDate = s.getEntryDate();
        BigDecimal pot = s.getPot();
        BigDecimal alertThreshold = s.getAlertThreshold();
        BigDecimal reviewThreshold = s.getReviewThreshold();
        return new SettingsView(limit == null ? null : limit.toPlainString(), s.getFloor().toPlainString(),
                s.getTerms(), s.getLatePct().toPlainString(), policyDate == null ? null : policyDate.toString(),
                periodNumberingFrom == null ? null : periodNumberingFrom.toString(), gradeTerms,
                cap == null ? null : cap.toPlainString(), dated(s),
                proofThreshold == null ? null : proofThreshold.toPlainString(), permissions(s), s.getGraceDays(),
                noteThreshold == null ? null : noteThreshold.toPlainString(),
                entryDate == null ? null : entryDate.toString(), gradeGrace, gradeProofThreshold,
                pot == null ? null : pot.toPlainString(), s.getParent(), s.getFiscalStartMonth(),
                alertThreshold == null ? null : alertThreshold.toPlainString(), s.getRounding(),
                reviewThreshold == null ? null : reviewThreshold.toPlainString(), s.getEscalateAfter(),
                s.getReviewSla(), s.getProofKinds().isEmpty() ? null : String.join(",", s.getProofKinds()),
                s.getDefaultGradeSet(), gradeClerkLimit, s.getScoreMid(), s.getScoreHigh(),
                s.isScoreLog() ? "on" : null, s.getMaxOpen(), s.getPendingSla(), s.getPolicyVersion(),
                policyVersions(s));
    }

    private static List<PolicyVersionView> policyVersions(Sheet s) {
        List<PolicyVersionView> out = new ArrayList<>();
        List<net.officefloor.hq.app.sheet.PolicyVersion> versions = s.getPolicyVersions();
        for (int i = 0; i < versions.size(); i++) {
            LocalDate from = versions.get(i).getFrom();
            out.add(new PolicyVersionView(i + 1, versions.get(i).getKey(), from == null ? null : from.toString(),
                    versions.get(i).getValue()));
        }
        return out;
    }

    private static Map<String, String> permissions(Sheet s) {
        Map<String, String> permissions = new LinkedHashMap<>();
        for (String action : SettingsService.PERMISSIONS.keySet()) {
            permissions.put(action, s.inForce(SettingsService.permissionKey(action), null)
                    .map(DatedSetting::getValue).orElse(""));
        }
        return permissions;
    }

    private static Map<String, List<DatedView>> dated(Sheet s) {
        Map<String, List<DatedView>> dated = new LinkedHashMap<>();
        for (String key : SettingsService.DATED_KEYS) {
            dated.put(key, new ArrayList<>());
        }
        s.getSettings().stream()
                .filter(d -> SettingsService.DATED_KEYS.contains(d.getKey()))
                .sorted(Comparator.comparing(DatedSetting::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .forEach(d -> dated.computeIfAbsent(d.getKey(), k -> new ArrayList<>())
                        .add(new DatedView(d.getFrom() == null ? null : d.getFrom().toString(), d.getValue())));
        return dated;
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
