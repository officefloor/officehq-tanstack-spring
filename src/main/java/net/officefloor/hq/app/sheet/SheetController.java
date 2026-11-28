package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
@Validated
public class SheetController {

    private static final List<String> GRADES = List.of("A", "B", "C");

    /**
     * The sheet: its today, and the value in force on its today of each dated setting — its clerk limit
     * (two decimals; null: no limit), its floor (two decimals), its terms (days), its late percent (two
     * decimals), each grade's own terms (null: the sheet's), its cap (null: none), its proof threshold (null: none) and its note threshold (null: none) — with its policy
     * date (null: the sheet's today) and period numbering from-date; and every dated value recorded,
     * by key, in from-date order.
     */
    public record SheetView(String id, LocalDate today, String clerkLimit, String floor, int terms,
            String latePct, LocalDate policyDate, LocalDate periodNumberingFrom, Map<String, Integer> gradeTerms,
            Map<String, Integer> gradeGrace, String cap, String proofThreshold, String noteThreshold, String reviewThreshold, Map<String, List<Settings.Entry>> dated, Map<String, String> perms,
            Integer graceDays, boolean archived, LocalDate entryDate, Map<String, String> gradeProofThreshold,
            Long lastSettleBatch, String pot, String parent, int fiscalStartMonth, String alertThreshold,
            String rounding, Integer escalateAfter, Integer reviewSla, String proofKinds, String defaultGrade,
            Map<String, String> gradeClerkLimit, Integer scoreMid, Integer scoreHigh, String scoreLog, Integer maxOpen, Integer pendingSla,
            List<LocalDate> policyVersions, int policyVersion) {
        static SheetView of(Sheet s, Settings settings, List<LocalDate> policyVersions) {
            LocalDate today = s.getToday();
            Map<String, Integer> gradeTerms = new LinkedHashMap<>();
            for (String g : GRADES) {
                gradeTerms.put(g, settings.gradeTermsOn(g, today));
            }
            Map<String, Integer> gradeGrace = new LinkedHashMap<>();
            for (String g : GRADES) {
                gradeGrace.put(g, settings.gradeGraceOn(g, today));
            }
            Map<String, String> gradeProofThreshold = new LinkedHashMap<>();
            for (String g : GRADES) {
                BigDecimal t = settings.gradeProofThresholdOn(g, today);
                gradeProofThreshold.put(g, t == null ? null : t.toPlainString());
            }
            Map<String, String> gradeClerkLimit = new LinkedHashMap<>();
            for (String g : GRADES) {
                BigDecimal t = settings.gradeClerkLimitOn(g, today);
                gradeClerkLimit.put(g, t == null ? null : t.toPlainString());
            }
            Map<String, String> perms = new LinkedHashMap<>();
            for (String a : Settings.PERM_ACTIONS) {
                String roles = settings.permRoles(a);
                perms.put(a, roles == null ? "" : roles);
            }
            BigDecimal limit = settings.clerkLimitOn(today);
            BigDecimal cap = settings.capOn(today);
            BigDecimal proofThreshold = settings.proofThresholdOn(today);
            BigDecimal noteThreshold = settings.noteThresholdOn(today);
            BigDecimal reviewThreshold = settings.reviewThresholdOn(today);
            return new SheetView(s.getId(), today,
                    limit == null ? null : limit.toPlainString(),
                    settings.floorOn(today).toPlainString(), settings.termsOn(today),
                    settings.latePctOn(today).toPlainString(), s.getPolicyDate(),
                    s.getPeriodNumberingFrom(), gradeTerms, gradeGrace,
                    cap == null ? null : cap.toPlainString(),
                    proofThreshold == null ? null : proofThreshold.toPlainString(),
                    noteThreshold == null ? null : noteThreshold.toPlainString(),
                    reviewThreshold == null ? null : reviewThreshold.toPlainString(), settings.recorded(), perms,
                    settings.graceDays(), s.isArchived(), settings.entryDate(), gradeProofThreshold,
                    s.getLastSettleBatch() == 0 ? null : s.getLastSettleBatch(),
                    settings.pot() == null ? null : settings.pot().toPlainString(), s.getParent(),
                    settings.fiscalStartMonth(),
                    settings.alertThreshold() == null ? null : settings.alertThreshold().toPlainString(),
                    settings.valueOn(Settings.ROUNDING, today), settings.escalateAfter(),
                    settings.reviewSla(), String.join(",", settings.proofKinds()),
                    settings.defaultGradeRecorded(), gradeClerkLimit,
                    settings.scoreMid(), settings.scoreHigh(), settings.scoreLog() ? Settings.ON : null, settings.maxOpen(), settings.pendingSla(),
                    policyVersions, policyVersions.size());
        }
    }

    /** A setting's new value; for the clerk limit an amount of 0.00 or more, up to two decimals, or blank: no limit. */
    public record SettingForm(
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String value,
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "the from-date must be a date")
        public boolean isFromDate() {
            return isDateOrBlank(from);
        }

        LocalDate fromDate() {
            return dateOrNone(from);
        }

        BigDecimal limitValue() {
            return value == null || value.isBlank() ? null
                    : new BigDecimal(value.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    /** The floor's (or late percent's) new value: 0.00 or more, up to two decimals. */
    public record FloorForm(
            @NotNull @Size(max = 30) @Pattern(regexp = "\\s*\\d{1,15}(\\.\\d{1,2})?\\s*") String value,
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "the from-date must be a date")
        public boolean isFromDate() {
            return isDateOrBlank(from);
        }

        LocalDate fromDate() {
            return dateOrNone(from);
        }

        BigDecimal floorValue() {
            return new BigDecimal(value.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    /** The terms' new value: a whole number of days, 0 to 36500. */
    public record TermsForm(
            @NotNull @Size(max = 30) @Pattern(regexp = "\\s*\\d{1,5}\\s*") String value,
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "the from-date must be a date")
        public boolean isFromDate() {
            return isDateOrBlank(from);
        }

        LocalDate fromDate() {
            return dateOrNone(from);
        }

        @AssertTrue(message = "terms must be 0 to 36500 days")
        public boolean isInRange() {
            return value == null || !value.trim().matches("\\d{1,5}") || termsValue() <= 36500;
        }

        int termsValue() {
            return Integer.parseInt(value.trim());
        }
    }

    /** A grade's terms' new value: a whole number of days, 0 to 36500, or blank: the sheet's terms. */
    public record GradeTermsForm(
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String value,
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "the from-date must be a date")
        public boolean isFromDate() {
            return isDateOrBlank(from);
        }

        LocalDate fromDate() {
            return dateOrNone(from);
        }

        @AssertTrue(message = "terms must be 0 to 36500 days")
        public boolean isInRange() {
            return value == null || !value.trim().matches("\\d{1,5}") || termsValue() <= 36500;
        }

        Integer termsValue() {
            return value == null || value.isBlank() ? null : Integer.valueOf(value.trim());
        }
    }

    /** A score threshold's new value: a whole number (may be negative), or blank: none. */
    public record ScoreThresholdForm(
            @Size(max = 30) @Pattern(regexp = "\\s*(-?\\d{1,9})?\\s*") String value,
            @Size(max = 30) String from,
            @NotBlank @Size(max = 100) String by) {

        Integer thresholdValue() {
            return value == null || value.isBlank() ? null : Integer.valueOf(value.trim());
        }
    }

    /** A date setting's new value (the policy date, period numbering from): a date (yyyy-mm-dd), or blank: the sheet's today. */
    public record DateForm(
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "the date must be a date")
        public boolean isDate() {
            try {
                dateValue();
                return true;
            } catch (RuntimeException e) {
                return false;
            }
        }

        LocalDate dateValue() {
            return value == null || value.isBlank() ? null : LocalDate.parse(value.trim());
        }
    }

    /**
     * A permission matrix entry's new value: a comma separated list of roles (clerk, steward), or blank:
     * the action's standing rule.
     */
    public record PermForm(
            @Size(max = 100) @Pattern(regexp = "\\s*([A-Za-z]+(\\s*,\\s*[A-Za-z]+)*)?\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "each entry must be a role")
        public boolean isRoles() {
            return rolesValue() == null || java.util.Arrays.stream(rolesValue().split(","))
                    .allMatch(r -> Role.parse(r).isPresent());
        }

        /** The roles, trimmed and comma separated; none when blank. */
        String rolesValue() {
            if (value == null || value.isBlank()) {
                return null;
            }
            return String.join(",", java.util.Arrays.stream(value.trim().split(","))
                    .map(r -> r.trim().toLowerCase()).toList());
        }
    }

    /** The proof kinds' new value: a comma separated list of kinds (receipt, photo), or blank: none. */
    public record ProofKindsForm(
            @Size(max = 100) @Pattern(regexp = "\\s*([A-Za-z]+(\\s*,\\s*[A-Za-z]+)*)?\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "each entry must be a proof kind (receipt or photo)")
        public boolean isKinds() {
            return kindsValue() == null || java.util.Arrays.stream(kindsValue().split(","))
                    .allMatch(k -> k.equals("receipt") || k.equals("photo"));
        }

        /** The kinds, trimmed, lower case and comma separated, each once; none when blank. */
        String kindsValue() {
            if (value == null || value.isBlank()) {
                return null;
            }
            return String.join(",", java.util.Arrays.stream(value.trim().split(","))
                    .map(k -> k.trim().toLowerCase()).distinct().toList());
        }
    }

    /** The default grade's new value: A, B or C, or blank: none (A). */
    public record GradeForm(
            @Size(max = 30) @Pattern(regexp = "\\s*([ABC])?\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        String gradeValue() {
            return value == null || value.isBlank() ? null : value.trim();
        }
    }

    private static boolean isDateOrBlank(String value) {
        try {
            dateOrNone(value);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static LocalDate dateOrNone(String value) {
        return value == null || value.isBlank() ? null : LocalDate.parse(value.trim());
    }

    /** The fiscal year start month's new value: a whole number, 1 to 12. */
    public record MonthForm(
            @NotNull @Size(max = 30) @Pattern(regexp = "\\s*(0?[1-9]|1[0-2])\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        int monthValue() {
            return Integer.parseInt(value.trim());
        }
    }

    /** The sheet's new parent: a sheet id, or blank: none. */
    public record ParentForm(@Size(max = 100) String value, @NotBlank @Size(max = 100) String by) {

        String parentValue() {
            return value == null || value.isBlank() ? null : value.trim();
        }
    }

    public record SetToday(@NotNull LocalDate today, @NotBlank @Size(max = 100) String by) {
    }

    private final SheetService service;
    private final RoleService roles;

    public SheetController(SheetService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    private SheetView view(Sheet sheet) {
        return SheetView.of(sheet, service.settings(sheet.getId()), service.policyVersionFroms(sheet.getId()));
    }

    private static String plain(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    /** Load (and, the first time, start) the sheet with this id. */
    @PostMapping("/{id}/load")
    public SheetView load(@PathVariable @NotBlank @Size(max = 100) String id) {
        return view(service.load(id.trim()));
    }

    /** The sheet as the store holds it now. */
    @GetMapping("/{id}")
    public SheetView get(@PathVariable @NotBlank @Size(max = 100) String id) {
        return view(service.load(id.trim()));
    }

    /** The sheet's policy versions, oldest first, each with the count of claims whose policy version it is. */
    @GetMapping("/{id}/policy-versions")
    public List<SheetService.PolicyVersionLine> policyVersions(@PathVariable @NotBlank @Size(max = 100) String id) {
        return service.policyVersionLines(id.trim());
    }

    /** Whether a sheet with this id exists (was ever loaded or written to); never starts one. */
    @GetMapping("/{id}/exists")
    public boolean exists(@PathVariable @NotBlank @Size(max = 100) String id) {
        return service.exists(id.trim());
    }

    /** The ids of the sheet's descendants (its children, theirs, and so on), nearest first. */
    @GetMapping("/{id}/descendants")
    public java.util.List<String> descendants(@PathVariable @NotBlank @Size(max = 100) String id) {
        return service.descendants(id.trim());
    }

    /**
     * The ids of every sheet of the sheet's whole tree (its root and all the root's descendants, the
     * sheet itself included), by sheet id.
     */
    @GetMapping("/{id}/whole-tree")
    public java.util.List<String> wholeTree(@PathVariable @NotBlank @Size(max = 100) String id) {
        return service.wholeTree(id.trim()).stream().sorted().toList();
    }

    /** The ids of the other sheets of the sheet's tree (its ancestors and descendants), by sheet id. */
    @GetMapping("/{id}/tree")
    public java.util.List<String> tree(@PathVariable @NotBlank @Size(max = 100) String id) {
        return service.tree(id.trim()).stream().sorted().toList();
    }

    /** Change the sheet's today. */
    @PutMapping("/{id}/today")
    public SheetView setToday(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SetToday body) {
        roles.require(id.trim(), body.by().trim(), "today", HttpStatus.FORBIDDEN, "your role may not change the sheet's today");
        return view(service.setToday(id.trim(), body.today(), body.by().trim()));
    }

    /** Who archives the sheet. */
    public record ArchiveForm(@NotBlank @Size(max = 100) String by) {
    }

    /** Archive the sheet: a steward only; from then on every change to it is refused. */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody ArchiveForm body) {
        String sheet = id.trim();
        String by = body.by().trim();
        if (roles.roleOf(sheet, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward can archive the sheet");
        }
        return view(service.archive(sheet, by));
    }

    /** Change the sheet's clerk limit. */
    @PutMapping("/{id}/settings/clerk-limit")
    public SheetView setClerkLimit(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SettingForm body) {
        return view(service.setDated(id.trim(), Settings.CLERK_LIMIT, plain(body.limitValue()), body.fromDate(), body.by().trim()));
    }

    /** Give a grade (A, B or C) its own clerk limit (blank: none — the sheet's); dated like the floor. */
    @PutMapping("/{id}/settings/clerk-limit-{grade:[ABC]}")
    public SheetView setGradeClerkLimit(@PathVariable @NotBlank @Size(max = 100) String id,
            @PathVariable String grade, @Valid @RequestBody SettingForm body) {
        return view(service.setDated(id.trim(), Settings.CLERK_LIMIT + "-" + grade, plain(body.limitValue()),
                body.fromDate(), body.by().trim()));
    }

    /** Change the sheet's cap (blank: no cap). */
    @PutMapping("/{id}/settings/cap")
    public SheetView setCap(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SettingForm body) {
        return view(service.setDated(id.trim(), Settings.CAP, plain(body.limitValue()), body.fromDate(), body.by().trim()));
    }

    /** Change the sheet's proof threshold (blank: none). */
    @PutMapping("/{id}/settings/proof-threshold")
    public SheetView setProofThreshold(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SettingForm body) {
        return view(service.setDated(id.trim(), Settings.PROOF_THRESHOLD, plain(body.limitValue()), body.fromDate(), body.by().trim()));
    }

    /** Give a grade (A, B or C) its own proof threshold (blank: none — the sheet's); dated like the floor. */
    @PutMapping("/{id}/settings/proof-threshold-{grade:[ABC]}")
    public SheetView setGradeProofThreshold(@PathVariable @NotBlank @Size(max = 100) String id,
            @PathVariable String grade, @Valid @RequestBody SettingForm body) {
        return view(service.setDated(id.trim(), Settings.PROOF_THRESHOLD + "-" + grade, plain(body.limitValue()),
                body.fromDate(), body.by().trim()));
    }

    /** Change the sheet's note threshold (blank: none). */
    @PutMapping("/{id}/settings/note-threshold")
    public SheetView setNoteThreshold(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SettingForm body) {
        return view(service.setDated(id.trim(), Settings.NOTE_THRESHOLD, plain(body.limitValue()), body.fromDate(), body.by().trim()));
    }

    /** Change the sheet's review threshold (blank: none); dated like the floor. */
    @PutMapping("/{id}/settings/review-threshold")
    public SheetView setReviewThreshold(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SettingForm body) {
        return view(service.setDated(id.trim(), Settings.REVIEW_THRESHOLD, plain(body.limitValue()), body.fromDate(), body.by().trim()));
    }

    /** Change the sheet's floor. */
    @PutMapping("/{id}/settings/floor")
    public SheetView setFloor(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody FloorForm body) {
        return view(service.setDated(id.trim(), Settings.FLOOR, plain(body.floorValue()), body.fromDate(), body.by().trim()));
    }

    /** The rounding mode's new value: half-up or half-even, or blank: none (the policy date decides). */
    public record RoundingForm(
            @Size(max = 30) @Pattern(regexp = "\\s*(half-up|half-even)?\\s*") String value,
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "the from-date must be a date")
        public boolean isFromDate() {
            return isDateOrBlank(from);
        }

        LocalDate fromDate() {
            return dateOrNone(from);
        }

        String roundingValue() {
            return value == null || value.isBlank() ? null : value.trim();
        }
    }

    /** Change the sheet's rounding mode (blank: none); dated like the floor. */
    @PutMapping("/{id}/settings/rounding")
    public SheetView setRounding(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody RoundingForm body) {
        return view(service.setDated(id.trim(), Settings.ROUNDING, body.roundingValue(), body.fromDate(), body.by().trim()));
    }

    /** Change the sheet's late percent. */
    @PutMapping("/{id}/settings/late-pct")
    public SheetView setLatePct(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody FloorForm body) {
        return view(service.setDated(id.trim(), Settings.LATE_PCT, plain(body.floorValue()), body.fromDate(), body.by().trim()));
    }

    /** Change the sheet's terms (days). */
    @PutMapping("/{id}/settings/terms")
    public SheetView setTerms(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody TermsForm body) {
        return view(service.setDated(id.trim(), Settings.TERMS, Integer.toString(body.termsValue()), body.fromDate(), body.by().trim()));
    }

    /** Give a grade (A, B or C) its own terms (days), or blank: the sheet's terms. */
    @PutMapping("/{id}/settings/terms-{grade:[ABC]}")
    public SheetView setGradeTerms(@PathVariable @NotBlank @Size(max = 100) String id,
            @PathVariable String grade, @Valid @RequestBody GradeTermsForm body) {
        return view(service.setDated(id.trim(), Settings.TERMS + "-" + grade,
                body.termsValue() == null ? null : body.termsValue().toString(), body.fromDate(), body.by().trim()));
    }

    /** Give a grade (A, B or C) grace days (a whole number, 0 to 36500), or blank: none; dated like the floor. */
    @PutMapping("/{id}/settings/grace-{grade:[ABC]}")
    public SheetView setGradeGrace(@PathVariable @NotBlank @Size(max = 100) String id,
            @PathVariable String grade, @Valid @RequestBody GradeTermsForm body) {
        return view(service.setDated(id.trim(), Settings.GRADE_GRACE_PREFIX + grade,
                body.termsValue() == null ? null : body.termsValue().toString(), body.fromDate(), body.by().trim()));
    }

    /** Give an action of the permission matrix to a comma separated list of roles (blank: its standing rule). */
    @PutMapping("/{id}/settings/perm-{action:open|settle|void|reassign|close|reopen|today}")
    public SheetView setPerm(@PathVariable @NotBlank @Size(max = 100) String id,
            @PathVariable String action, @Valid @RequestBody PermForm body) {
        return view(service.setUndated(id.trim(), Settings.PERM_PREFIX + action, body.rolesValue(), body.by().trim()));
    }

    /** Change the sheet's proof kinds (a comma separated list of receipt and photo; blank: none); not dated. */
    @PutMapping("/{id}/settings/proof-kinds")
    public SheetView setProofKinds(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody ProofKindsForm body) {
        return view(service.setUndated(id.trim(), Settings.PROOF_KINDS, body.kindsValue(), body.by().trim()));
    }

    /** Change the sheet's grace days (a whole number of days, 0 to 36500; blank: off); not dated. */
    @PutMapping("/{id}/settings/grace-days")
    public SheetView setGraceDays(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody GradeTermsForm body) {
        return view(service.setUndated(id.trim(), Settings.GRACE_DAYS,
                body.termsValue() == null ? null : body.termsValue().toString(), body.by().trim()));
    }

    /** Change the sheet's escalation gap (a whole number of days, 0 to 36500; blank: off); not dated. */
    @PutMapping("/{id}/settings/escalate-after")
    public SheetView setEscalateAfter(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody GradeTermsForm body) {
        return view(service.setUndated(id.trim(), Settings.ESCALATE_AFTER,
                body.termsValue() == null ? null : body.termsValue().toString(), body.by().trim()));
    }

    /** Change the sheet's review SLA (a whole number of days, 0 to 36500; blank: none); not dated. */
    @PutMapping("/{id}/settings/review-sla")
    public SheetView setReviewSla(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody GradeTermsForm body) {
        return view(service.setUndated(id.trim(), Settings.REVIEW_SLA,
                body.termsValue() == null ? null : body.termsValue().toString(), body.by().trim()));
    }

    /** Change the sheet's pending SLA (a whole number of days, 0 to 36500; blank: none); not dated. */
    @PutMapping("/{id}/settings/pending-sla")
    public SheetView setPendingSla(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody GradeTermsForm body) {
        return view(service.setUndated(id.trim(), Settings.PENDING_SLA,
                body.termsValue() == null ? null : body.termsValue().toString(), body.by().trim()));
    }

    /** Change the sheet's maximum of open claims per person (a whole number; blank: none); not dated. */
    @PutMapping("/{id}/settings/max-open")
    public SheetView setMaxOpen(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody GradeTermsForm body) {
        return view(service.setUndated(id.trim(), Settings.MAX_OPEN,
                body.termsValue() == null ? null : body.termsValue().toString(), body.by().trim()));
    }

    /** Change the sheet's score mid threshold (a whole number; blank: none); not dated. */
    @PutMapping("/{id}/settings/score-mid")
    public SheetView setScoreMid(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody ScoreThresholdForm body) {
        return view(service.setUndated(id.trim(), Settings.SCORE_MID,
                body.thresholdValue() == null ? null : body.thresholdValue().toString(), body.by().trim()));
    }

    /** Change the sheet's score high threshold (a whole number; blank: none); not dated. */
    @PutMapping("/{id}/settings/score-high")
    public SheetView setScoreHigh(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody ScoreThresholdForm body) {
        return view(service.setUndated(id.trim(), Settings.SCORE_HIGH,
                body.thresholdValue() == null ? null : body.thresholdValue().toString(), body.by().trim()));
    }

    /** The score log switch's new value: on, or blank: off. */
    public record SwitchForm(
            @Size(max = 30) @Pattern(regexp = "\\s*(on)?\\s*") String value,
            @Size(max = 30) String from,
            @NotBlank @Size(max = 100) String by) {

        String switchValue() {
            return value == null || value.isBlank() ? null : value.trim();
        }
    }

    /** Change the sheet's score log switch (on; blank: off); not dated. */
    @PutMapping("/{id}/settings/score-log")
    public SheetView setScoreLog(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SwitchForm body) {
        return view(service.setUndated(id.trim(), Settings.SCORE_LOG, body.switchValue(), body.by().trim()));
    }

    /** Change the sheet's pot (an amount, two decimals; blank: none); not dated. */
    @PutMapping("/{id}/settings/pot")
    public SheetView setPot(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SettingForm body) {
        return view(service.setUndated(id.trim(), Settings.POT, plain(body.limitValue()), body.by().trim()));
    }

    /** Change the sheet's alert threshold (an amount, two decimals; blank: off); not dated. */
    @PutMapping("/{id}/settings/alert-threshold")
    public SheetView setAlertThreshold(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SettingForm body) {
        return view(service.setUndated(id.trim(), Settings.ALERT_THRESHOLD, plain(body.limitValue()), body.by().trim()));
    }

    /** Change the sheet's fiscal year start month (1 to 12); not dated. */
    @PutMapping("/{id}/settings/fiscal-start-month")
    public SheetView setFiscalStartMonth(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody MonthForm body) {
        return view(service.setUndated(id.trim(), Settings.FISCAL_START_MONTH,
                Integer.toString(body.monthValue()), body.by().trim()));
    }

    /** Change the sheet's default grade (A, B or C; blank: none — A); not dated, it changes no one. */
    @PutMapping("/{id}/settings/default-grade")
    public SheetView setDefaultGrade(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody GradeForm body) {
        return view(service.setUndated(id.trim(), Settings.DEFAULT_GRADE, body.gradeValue(), body.by().trim()));
    }

    /** Change the sheet's entry date (blank: off — a new claim defaults to the sheet's today); not dated. */
    @PutMapping("/{id}/settings/entry-date")
    public SheetView setEntryDate(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody DateForm body) {
        LocalDate date = body.dateValue();
        return view(service.setUndated(id.trim(), Settings.ENTRY_DATE, date == null ? null : date.toString(),
                body.by().trim()));
    }

    /** Change the sheet's policy date (blank: the sheet's today). */
    @PutMapping("/{id}/settings/policy-date")
    public SheetView setPolicyDate(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody DateForm body) {
        return view(service.setPolicyDate(id.trim(), body.dateValue(), body.by().trim()));
    }

    /** Change the sheet's period numbering from-date (blank: off). */
    @PutMapping("/{id}/settings/period-numbering-from")
    public SheetView setPeriodNumberingFrom(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody DateForm body) {
        return view(service.setPeriodNumberingFrom(id.trim(), body.dateValue(), body.by().trim()));
    }

    /**
     * Name the sheet's parent sheet (blank: none); not dated. Refused when it is the sheet itself, a sheet
     * never loaded, or one that has this sheet as an ancestor.
     */
    @PutMapping("/{id}/settings/parent")
    public SheetView setParent(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody ParentForm body) {
        return view(service.setParent(id.trim(), body.parentValue(), body.by().trim()));
    }
}
