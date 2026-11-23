package net.officefloor.hq.app.access;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.sheet.DatedSettings;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class AccessController {

    /** A role as entered: clerk, steward, viewer or restricted. */
    public record RoleRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "clerk|steward|viewer|restricted") String role) {
    }

    /** A delegation as entered: the user name, a from-date (blank: the sheet's today) and a to-date (blank: the from-date). */
    public record DelegationRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 100) String delegate,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String to) {
    }

    /** A delegation of the steward role: to whom, by which steward, from and to (inclusive). */
    public record DelegationView(long id, String user, String delegator, String from, String to) {
        static DelegationView of(Delegation d) {
            return new DelegationView(d.getId(), d.getUserName(), d.getDelegator(), d.getFrom().toString(),
                    d.getTo().toString());
        }
    }

    public record RoleView(String user, String role) {
        static RoleView of(SheetRole r) {
            return new RoleView(r.getUserName(), r.getRole().name());
        }
    }

    /** The clerk limit as entered: blank for no limit, else 0.00 or more with up to two decimals. */
    public record ClerkLimitRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,12}(\\.\\d{1,2})?") String value,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from) {
    }

    /** The floor as entered: 0.00 or more with up to two decimals. */
    public record FloorRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\d{1,12}(\\.\\d{1,2})?") String value,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from) {
    }

    /** The cap as entered: blank for no cap, else 0.00 or more with up to two decimals. */
    public record CapRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,12}(\\.\\d{1,2})?") String value,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from) {
    }

    /** The proof threshold as entered: blank for none, else 0.00 or more with up to two decimals. */
    public record ProofThresholdRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,12}(\\.\\d{1,2})?") String value,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from) {
    }

    /** The note threshold as entered: blank for none, else 0.00 or more with up to two decimals. */
    public record NoteThresholdRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,12}(\\.\\d{1,2})?") String value,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from) {
    }

    /** The review threshold as entered: blank for none, else 0.00 or more with up to two decimals. */
    public record ReviewThresholdRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,12}(\\.\\d{1,2})?") String value,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from) {
    }

    /** The terms as entered: a whole number of days, 0 to 9999. */
    public record TermsRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\d{1,4}") String value,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from) {
    }

    /** The late percent as entered: 0.00 or more with up to two decimals. */
    public record LatePctRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\d{1,10}(\\.\\d{1,2})?") String value,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from) {
    }

    /** The rounding mode as entered: blank for none, else half-up or half-even. */
    public record RoundingRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|half-up|half-even") String value,
            @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from) {
    }

    /** The policy date as entered: blank for the sheet's today, else a date (yyyy-mm-dd). */
    public record PolicyDateRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String value) {
    }

    /** The period numbering from-date as entered: blank for off, else a date (yyyy-mm-dd). */
    public record PeriodNumberingFromRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String value) {
    }

    /** The entry date as entered: blank for off, else a date (yyyy-mm-dd). */
    public record EntryDateRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String value) {
    }

    /** The pot as entered: blank for none, else 0.00 or more with up to two decimals. */
    public record PotRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,12}(\\.\\d{1,2})?") String value) {
    }

    /** The alert threshold as entered: blank for off, else 0.00 or more with up to two decimals. */
    public record AlertThresholdRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,12}(\\.\\d{1,2})?") String value) {
    }

    /** The proof kinds as entered: blank for none, else a comma separated list of receipt and photo. */
    public record ProofKindsRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\s*|\\s*(receipt|photo)\\s*(,\\s*(receipt|photo)\\s*)*") String value) {
    }

    /** The default grade as entered: blank for A, else one of the grades. */
    public record DefaultGradeRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\s*(A|B|C)?\\s*") String value) {
    }

    /** The parent sheet as entered: blank for none, else a sheet id. */
    public record ParentRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Size(max = 100) String value) {
    }

    /** The grace days as entered: blank for off, else a whole number of days, 0 to 9999. */
    public record GraceDaysRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,4}") String value) {
    }

    /** The score log switch as entered: on, or blank for off. */
    public record ScoreLogRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|on") String value) {
    }

    /** A score threshold as entered: blank for unset, else a whole number (may be negative). */
    public record ScoreThresholdRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|-?\\d{1,6}") String value) {
    }

    /** The fiscal year start month as entered: a whole number, 1 to 12. */
    public record FiscalStartMonthRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "0?[1-9]|1[0-2]") String value) {
    }

    /** A grade's grace days as entered: blank for none, else a whole number of days; from a date (blank: the sheet's today). */
    public record GradeGraceRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,4}") String value, @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String from) {
    }

    /** A permission entry as entered: a comma separated list of roles, blank for the standing rule. */
    public record PermissionRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Size(max = 100) String value) {
    }

    /**
     * The sheet's settings, each dated one as in force on the sheet's today; a blank clerk limit or
     * cap is none, a blank policy date is the sheet's today. Terms are in days. The permissions
     * are the roles allowed each action, by action (blank: the standing rule); they are not dated.
     * The policy version is the current one: how many changes the policy settings have had.
     */
    public record SettingsView(String clerkLimit, String floor, String terms, String latePct, String policyDate,
            String periodNumberingFrom, Map<String, String> gradeTerms, String cap,
            String proofThreshold, Map<String, String> permissions, String graceDays, String noteThreshold,
            String entryDate, Map<String, String> gradeGrace, Map<String, String> gradeProofThreshold,
            String pot, String parent, String fiscalStartMonth, String alertThreshold, String rounding, String reviewThreshold,
            String escalateAfter, String reviewSla, String proofKinds, String defaultGrade,
            Map<String, String> gradeClerkLimit, String scoreMid, String scoreHigh, String scoreLog, String maxOpen,
            String pendingSla, String policyVersion) {
        static SettingsView of(DatedSettings dated, LocalDate today, LocalDate policyDate,
                LocalDate periodNumberingFrom, Map<String, String> permissions, Integer graceDays,
                LocalDate entryDate, BigDecimal pot, String parent, int fiscalStartMonth,
                BigDecimal alertThreshold, Integer escalateAfter, Integer reviewSla, String proofKinds, String defaultGrade,
                Integer scoreMid, Integer scoreHigh, boolean scoreLog, Integer maxOpen, List<Grade> grades,
                Integer pendingSla, int policyVersion) {
            Map<String, String> byGrade = new LinkedHashMap<>();
            for (Grade g : grades) {
                byGrade.put(g.name(), Integer.toString(dated.termsOn(g, today)));
            }
            Map<String, String> graceByGrade = new LinkedHashMap<>();
            for (Grade g : grades) {
                Integer grace = dated.graceOn(g, today);
                graceByGrade.put(g.name(), grace == null ? "" : grace.toString());
            }
            Map<String, String> limitByGrade = new LinkedHashMap<>();
            for (Grade g : grades) {
                BigDecimal own = dated.gradeClerkLimitOn(g, today);
                limitByGrade.put(g.name(), own == null ? "" : own.toPlainString());
            }
            Map<String, String> proofByGrade = new LinkedHashMap<>();
            for (Grade g : grades) {
                BigDecimal own = dated.gradeProofThresholdOn(g, today);
                proofByGrade.put(g.name(), own == null ? "" : own.toPlainString());
            }
            BigDecimal limit = dated.clerkLimitOn(today);
            BigDecimal cap = dated.capOn(today);
            BigDecimal proofThreshold = dated.proofThresholdOn(today);
            BigDecimal noteThreshold = dated.noteThresholdOn(today);
            BigDecimal reviewThreshold = dated.reviewThresholdOn(today);
            return new SettingsView(limit == null ? "" : limit.toPlainString(),
                    dated.floorOn(today).toPlainString(), Integer.toString(dated.termsOn(today)),
                    dated.latePctOn(today).toPlainString(), policyDate == null ? "" : policyDate.toString(),
                    periodNumberingFrom == null ? "" : periodNumberingFrom.toString(), byGrade,
                    cap == null ? "" : cap.toPlainString(),
                    proofThreshold == null ? "" : proofThreshold.toPlainString(), permissions,
                    graceDays == null ? "" : graceDays.toString(),
                    noteThreshold == null ? "" : noteThreshold.toPlainString(),
                    entryDate == null ? "" : entryDate.toString(), graceByGrade, proofByGrade,
                    pot == null ? "" : pot.setScale(2).toPlainString(), parent == null ? "" : parent,
                    Integer.toString(fiscalStartMonth),
                    alertThreshold == null ? "" : alertThreshold.setScale(2).toPlainString(),
                    dated.roundingOn(today) == null ? "" : dated.roundingOn(today),
                    reviewThreshold == null ? "" : reviewThreshold.toPlainString(),
                    escalateAfter == null ? "" : escalateAfter.toString(),
                    reviewSla == null ? "" : reviewSla.toString(),
                    proofKinds == null ? "" : proofKinds, defaultGrade == null ? "" : defaultGrade,
                    limitByGrade, scoreMid == null ? "" : scoreMid.toString(),
                    scoreHigh == null ? "" : scoreHigh.toString(), scoreLog ? "on" : "",
                    maxOpen == null ? "" : maxOpen.toString(),
                    pendingSla == null ? "" : pendingSla.toString(), Integer.toString(policyVersion));
        }
    }

    private final AccessService service;
    private final RollupService rollup;

    private final net.officefloor.hq.app.grade.GradeCatalog catalog;

    public AccessController(AccessService service, RollupService rollup,
            net.officefloor.hq.app.grade.GradeCatalog catalog) {
        this.catalog = catalog;
        this.service = service;
        this.rollup = rollup;
    }

    private SettingsView settingsOf(String sheet) {
        return SettingsView.of(service.settings(sheet), service.today(sheet), service.policyDate(sheet),
                service.periodNumberingFrom(sheet), service.permissions(sheet), service.graceDays(sheet),
                service.entryDate(sheet), service.pot(sheet), service.parent(sheet), service.fiscalStartMonth(sheet),
                service.alertThreshold(sheet), service.escalateAfter(sheet),
                service.reviewSla(sheet), service.proofKinds(sheet), service.defaultGrade(sheet),
                service.scoreMid(sheet), service.scoreHigh(sheet), service.scoreLog(sheet),
                service.maxOpen(sheet), catalog.of(sheet), service.pendingSla(sheet),
                service.policyVersions(sheet).current());
    }

    /** A from-date as entered: blank or missing for none (the sheet's today), else a date. */
    private static LocalDate fromDate(String from) {
        return dateOrNull(from == null ? "" : from);
    }

    private static LocalDate dateOrNull(String value) {
        try {
            return value.isEmpty() ? null : LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + value);
        }
    }

    @GetMapping("/roles")
    public List<RoleView> roles(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.roles(sheet).stream().map(RoleView::of).toList();
    }

    /** The role the user acts in on the sheet's today (a delegation in force makes them a steward). */
    @GetMapping("/role-of/{name}")
    public RoleView roleOf(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name) {
        return new RoleView(name.strip(), service.roleOf(sheet, name).name());
    }

    @PutMapping("/roles/{name}")
    public RoleView setRole(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name, @RequestBody @Valid RoleRequest request) {
        return RoleView.of(service.setRole(sheet, request.user(), name, Role.valueOf(request.role())));
    }

    @GetMapping("/delegations")
    public List<DelegationView> delegations(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.delegations(sheet).stream().map(DelegationView::of).toList();
    }

    @PostMapping("/delegations")
    public DelegationView delegate(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid DelegationRequest request) {
        return DelegationView.of(service.delegate(sheet, request.user(), request.delegate(),
                fromDate(request.from()), fromDate(request.to())));
    }

    @GetMapping("/settings")
    public SettingsView settings(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return settingsOf(sheet);
    }

    @PutMapping("/settings/clerk-limit")
    public SettingsView setClerkLimit(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ClerkLimitRequest request) {
        String v = request.value();
        LocalDate from = fromDate(request.from());
        service.setClerkLimit(sheet, request.user(), v.isEmpty() ? null : new BigDecimal(v), from);
        return settingsOf(sheet);
    }

    /** Records a grade's own clerk limit (blank: none, the sheet's applies) from a date; a clerk's
     *  settle of a claim whose person has that grade on the sheet's today is judged against it. */
    @PutMapping("/settings/clerk-limit/{grade}")
    public SettingsView setGradeClerkLimit(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable Grade grade, @RequestBody @Valid ClerkLimitRequest request) {
        String v = request.value();
        service.setClerkLimit(sheet, request.user(), grade, v.isEmpty() ? null : new BigDecimal(v),
                fromDate(request.from()));
        return settingsOf(sheet);
    }

    /** Sets the floor; every live due moves with it, so the change is followed by its rollup. */
    @PutMapping("/settings/floor")
    public SettingsView setFloor(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid FloorRequest request) {
        LocalDate from = fromDate(request.from());
        rollup.change(sheet, request.user(), () -> service.setFloor(sheet, request.user(), new BigDecimal(request.value()), from));
        return settingsOf(sheet);
    }

    /** Records the rounding mode (blank: none) from a date; it decides how every live due of a claim
     *  dated in its span is rounded, so the change is followed by its rollup. */
    @PutMapping("/settings/rounding")
    public SettingsView setRounding(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid RoundingRequest request) {
        String v = request.value();
        LocalDate from = fromDate(request.from());
        rollup.change(sheet, request.user(), () -> service.setRounding(sheet, request.user(), v.isEmpty() ? null : v, from));
        return settingsOf(sheet);
    }

    /** Sets the cap (blank: none); it bounds every person's due-total, so the change is followed by its rollup. */
    @PutMapping("/settings/cap")
    public SettingsView setCap(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid CapRequest request) {
        String v = request.value();
        LocalDate from = fromDate(request.from());
        rollup.change(sheet, request.user(), () -> service.setCap(sheet, request.user(), v.isEmpty() ? null : new BigDecimal(v), from));
        return settingsOf(sheet);
    }

    /** Records the proof threshold (blank: none) from a date; it moves no figure, only which claims
     *  need a proof before they are settled or approved. */
    @PutMapping("/settings/proof-threshold")
    public SettingsView setProofThreshold(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ProofThresholdRequest request) {
        String v = request.value();
        service.setProofThreshold(sheet, request.user(), v.isEmpty() ? null : new BigDecimal(v),
                fromDate(request.from()));
        return settingsOf(sheet);
    }

    /** Records a grade's own proof threshold (blank: none) from a date; a claim whose person's grade on
     *  its date has one in force on that date uses it in place of the sheet's. It moves no figure. */
    @PutMapping("/settings/proof-threshold/{grade}")
    public SettingsView setGradeProofThreshold(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable Grade grade, @RequestBody @Valid ProofThresholdRequest request) {
        String v = request.value();
        service.setProofThreshold(sheet, request.user(), grade, v.isEmpty() ? null : new BigDecimal(v),
                fromDate(request.from()));
        return settingsOf(sheet);
    }

    /** Records the review threshold (blank: none) from a date; it moves no figure, only which claims
     *  go to REVIEW when opened. */
    @PutMapping("/settings/review-threshold")
    public SettingsView setReviewThreshold(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ReviewThresholdRequest request) {
        String v = request.value();
        service.setReviewThreshold(sheet, request.user(), v.isEmpty() ? null : new BigDecimal(v),
                fromDate(request.from()));
        return settingsOf(sheet);
    }

    /** Records the note threshold (blank: none) from a date; it moves no figure, only which claims
     *  need a note before they are opened. */
    @PutMapping("/settings/note-threshold")
    public SettingsView setNoteThreshold(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid NoteThresholdRequest request) {
        String v = request.value();
        service.setNoteThreshold(sheet, request.user(), v.isEmpty() ? null : new BigDecimal(v),
                fromDate(request.from()));
        return settingsOf(sheet);
    }

    /** Records the sheet's terms from a date; they fix the due-by of claims created while the sheet's today is on or after it, whose grade has no terms of its own in force. */
    @PutMapping("/settings/terms")
    public SettingsView setTerms(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid TermsRequest request) {
        service.setTerms(sheet, request.user(), Integer.parseInt(request.value()), fromDate(request.from()));
        return settingsOf(sheet);
    }

    /** Records a grade's own terms from a date; they fix the due-by of the grade's claims created while the sheet's today is on or after it. */
    @PutMapping("/settings/terms/{grade}")
    public SettingsView setGradeTerms(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable Grade grade, @RequestBody @Valid TermsRequest request) {
        service.setTerms(sheet, request.user(), grade, Integer.parseInt(request.value()), fromDate(request.from()));
        return settingsOf(sheet);
    }

    /** Records a grade's grace days (blank: none) from a date; they move which of the grade's claims
     *  are overdue and their late charges, so the change is followed by its rollup. */
    @PutMapping("/settings/grace/{grade}")
    public SettingsView setGradeGrace(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable Grade grade, @RequestBody @Valid GradeGraceRequest request) {
        String v = request.value();
        LocalDate from = fromDate(request.from());
        rollup.change(sheet, request.user(),
                () -> service.setGrace(sheet, request.user(), grade, v.isEmpty() ? null : Integer.valueOf(v), from));
        return settingsOf(sheet);
    }

    /** Sets the late percent; it moves every overdue claim's due, so the change is followed by its rollup. */
    @PutMapping("/settings/late-pct")
    public SettingsView setLatePct(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid LatePctRequest request) {
        LocalDate from = fromDate(request.from());
        rollup.change(sheet, request.user(),
                () -> service.setLatePct(sheet, request.user(), new BigDecimal(request.value()), from));
        return settingsOf(sheet);
    }

    /** Sets the policy date; it decides how every live due is rounded, so the change is followed by its rollup. */
    @PutMapping("/settings/policy-date")
    public SettingsView setPolicyDate(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid PolicyDateRequest request) {
        LocalDate date;
        try {
            date = request.value().isEmpty() ? null : LocalDate.parse(request.value());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + request.value());
        }
        rollup.change(sheet, request.user(), () -> service.setPolicyDate(sheet, request.user(), date));
        return settingsOf(sheet);
    }

    /** Sets the period numbering from-date; it moves no figure, only how claims settled later are numbered. */
    @PutMapping("/settings/period-numbering-from")
    public SettingsView setPeriodNumberingFrom(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid PeriodNumberingFromRequest request) {
        LocalDate date;
        try {
            date = request.value().isEmpty() ? null : LocalDate.parse(request.value());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + request.value());
        }
        service.setPeriodNumberingFrom(sheet, request.user(), date);
        return settingsOf(sheet);
    }

    /** Sets the entry date (blank: off); not dated, it moves no figure, only the default date of a new claim. */
    @PutMapping("/settings/entry-date")
    public SettingsView setEntryDate(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid EntryDateRequest request) {
        service.setEntryDate(sheet, request.user(), dateOrNull(request.value()));
        return settingsOf(sheet);
    }

    /** Sets the pot (blank: none); not dated, it moves the cuts, which count against the cap, so the change is followed by its rollup. */
    @PutMapping("/settings/pot")
    public SettingsView setPot(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid PotRequest request) {
        String v = request.value();
        rollup.change(sheet, request.user(), () -> {
            service.setPot(sheet, request.user(), v.isEmpty() ? null : new BigDecimal(v).setScale(2));
            return null;
        });
        return settingsOf(sheet);
    }

    /** Sets the alert threshold (blank: off); not dated, it moves no figure, only the ALERT lines that follow a change. */
    @PutMapping("/settings/alert-threshold")
    public SettingsView setAlertThreshold(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid AlertThresholdRequest request) {
        String v = request.value();
        service.setAlertThreshold(sheet, request.user(), v.isEmpty() ? null : new BigDecimal(v).setScale(2));
        return settingsOf(sheet);
    }

    /** Sets the proof kinds (blank: none); not dated, it moves no figure, only which claims above the
     *  proof threshold need a proof of each listed kind before they are settled or approved. */
    @PutMapping("/settings/proof-kinds")
    public SettingsView setProofKinds(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ProofKindsRequest request) {
        String v = String.join(",", java.util.Arrays.stream(request.value().split(","))
                .map(String::trim).filter(k -> !k.isEmpty()).distinct().toList());
        service.setProofKinds(sheet, request.user(), v.isEmpty() ? null : v);
        return settingsOf(sheet);
    }

    /** Sets the default grade (blank: A); not dated, it changes no one, only the grade a quick-added
     *  person, or an imported line with a blank grade, takes. */
    @PutMapping("/settings/default-grade")
    public SettingsView setDefaultGrade(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid DefaultGradeRequest request) {
        String v = request.value().strip();
        service.setDefaultGrade(sheet, request.user(), v.isEmpty() ? null : v);
        return settingsOf(sheet);
    }

    /** Sets the parent sheet (blank: none); not dated, it moves the rate of every grade with none of its
     *  own in force on a date, so the change is followed by its rollup. */
    @PutMapping("/settings/parent")
    public SettingsView setParent(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ParentRequest request) {
        String v = request.value().trim();
        rollup.change(sheet, request.user(), () -> service.setParent(sheet, request.user(), v.isEmpty() ? null : v));
        return settingsOf(sheet);
    }

    /** Sets the grace days (blank: off); not dated, it moves no figure, only which periods a change of today closes. */
    @PutMapping("/settings/grace-days")
    public SettingsView setGraceDays(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid GraceDaysRequest request) {
        String v = request.value();
        service.setGraceDays(sheet, request.user(), v.isEmpty() ? null : Integer.parseInt(v));
        return settingsOf(sheet);
    }

    /** Sets the escalation gap in days (blank: off); not dated, it moves no figure, only which reminders escalate. */
    @PutMapping("/settings/escalate-after")
    public SettingsView setEscalateAfter(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid GraceDaysRequest request) {
        String v = request.value();
        service.setEscalateAfter(sheet, request.user(), v.isEmpty() ? null : Integer.parseInt(v));
        return settingsOf(sheet);
    }

    /** Sets the most OPEN or PENDING claims a person may hold (blank: none); not dated, it moves no figure. */
    @PutMapping("/settings/max-open")
    public SettingsView setMaxOpen(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid GraceDaysRequest request) {
        String v = request.value();
        service.setMaxOpen(sheet, request.user(), v.isEmpty() ? null : Integer.parseInt(v));
        return settingsOf(sheet);
    }

    /** Sets the review SLA in days (blank: none); not dated, it moves no figure, only which REVIEW claims show late. */
    @PutMapping("/settings/review-sla")
    public SettingsView setReviewSla(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid GraceDaysRequest request) {
        String v = request.value();
        service.setReviewSla(sheet, request.user(), v.isEmpty() ? null : Integer.parseInt(v));
        return settingsOf(sheet);
    }

    /** Sets the pending SLA in days (blank: none); not dated, it moves no figure, only which PENDING claims show late. */
    @PutMapping("/settings/pending-sla")
    public SettingsView setPendingSla(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid GraceDaysRequest request) {
        String v = request.value();
        service.setPendingSla(sheet, request.user(), v.isEmpty() ? null : Integer.parseInt(v));
        return settingsOf(sheet);
    }

    /** Sets the MID score threshold (blank: unset); not dated, it moves no figure, only the bands shown. */
    @PutMapping("/settings/score-mid")
    public SettingsView setScoreMid(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ScoreThresholdRequest request) {
        String v = request.value();
        service.setScoreMid(sheet, request.user(), v.isEmpty() ? null : Integer.parseInt(v));
        return settingsOf(sheet);
    }

    /** Sets the HIGH score threshold (blank: unset); not dated, it moves no figure, only the bands shown. */
    @PutMapping("/settings/score-high")
    public SettingsView setScoreHigh(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ScoreThresholdRequest request) {
        String v = request.value();
        service.setScoreHigh(sheet, request.user(), v.isEmpty() ? null : Integer.parseInt(v));
        return settingsOf(sheet);
    }

    /** Sets the score log switch (on, blank: off); not dated, it moves no figure, only what a change of today writes. */
    @PutMapping("/settings/score-log")
    public SettingsView setScoreLog(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ScoreLogRequest request) {
        service.setScoreLog(sheet, request.user(), "on".equals(request.value()));
        return settingsOf(sheet);
    }

    /** Sets the fiscal year start month (1 to 12); not dated, it moves no figure, only the fiscal year each period falls in. */
    @PutMapping("/settings/fiscal-start-month")
    public SettingsView setFiscalStartMonth(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid FiscalStartMonthRequest request) {
        service.setFiscalStartMonth(sheet, request.user(), Integer.parseInt(request.value()));
        return settingsOf(sheet);
    }

    /** Sets which roles may take an action (blank: the standing rule); not dated, it moves no figure. */
    @PutMapping("/settings/perm/{action}")
    public SettingsView setPermission(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 20) String action, @RequestBody @Valid PermissionRequest request) {
        Action a = Action.ofKey(action);
        if (a == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such action: " + action);
        }
        service.setPermission(sheet, request.user(), a, request.value());
        return settingsOf(sheet);
    }
}
