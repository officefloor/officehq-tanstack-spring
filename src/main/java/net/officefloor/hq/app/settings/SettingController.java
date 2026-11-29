package net.officefloor.hq.app.settings;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's settings (the clerk limit, the floor, the terms, the late percent, the policy date) and the role it gives each user name (clerk unless made a steward). */
@RestController
@RequestMapping("/api/sheets/{sheet}")
public class SettingController {

    /** The settings as the screen shows them, by key — a dated setting's value in force on the sheet's today; a blank
     *  setting is null — and every value recorded for each dated setting, oldest from-date first. */
    public record SettingsView(Map<String, String> values, Map<String, List<DatedView>> dated, List<PolicyView> policy) {}

    /** A policy version: its number, its from-date (null: none, it counts on every date), the setting its change set
     *  and the value it set (null: blank). */
    public record PolicyView(int number, String from, String key, String value) {}

    /** A dated setting's value (null: blank) from a date. */
    public record DatedView(String from, String value) {}

    public record RoleView(String user, String role) {
        static RoleView of(UserRole r) { return new RoleView(r.getUserName(), r.getRole().label()); }
    }

    /** A setting's value: an amount with up to two decimals; the clerk limit may also be blank (null). A dated setting
     *  may carry a from-date (YYYY-MM-DD; blank: the sheet's today). */
    public record SettingForm(@Size(max = 200) String value, @Size(max = 20) String from) {}

    /** A user name and a role: clerk, steward, viewer or restricted. */
    public record RoleForm(@NotBlank @Size(max = 200) String user, @NotNull String role) {}

    /** A user name, and a from-date and a to-date (YYYY-MM-DD; blank: the sheet's today). */
    public record DelegateForm(@NotBlank @Size(max = 200) String user, @Size(max = 20) String from, @Size(max = 20) String to) {}

    public record DelegationView(long id, String user, String by, String from, String to) {
        static DelegationView of(Delegation d) {
            return new DelegationView(d.getId(), d.getUserName(), d.getDelegatedBy(), d.getFromDate().toString(), d.getToDate().toString());
        }
    }

    private static final String ID = "[A-Za-z0-9._-]{1,200}";
    private static final String SCORE = "-?\\d{1,9}";
    private static final String DAYS = "\\d{1,4}";
    private static final String PERCENT = "\\d{1,5}(\\.\\d{1,2})?";
    private static final String AMOUNT = "\\d{1,10}(\\.\\d{1,2})?";

    private final SettingService service;
    private final net.officefloor.hq.app.people.SheetGradeRepository sheetGrades;

    public SettingController(SettingService service, net.officefloor.hq.app.people.SheetGradeRepository sheetGrades) {
        this.service = service;
        this.sheetGrades = sheetGrades;
    }

    /** The sheet's descendants (its children, their children, and so on), nearest first. */
    @GetMapping("/descendants")
    public List<String> descendants(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.descendants(sheet);
    }

    /** The other sheets of the sheet's tree: its ancestors (nearest first), then its descendants (nearest first). */
    @GetMapping("/tree")
    public List<String> tree(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.tree(sheet);
    }

    @GetMapping("/settings")
    public SettingsView settings(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        Map<String, String> values = new TreeMap<>();
        values.put(Setting.CLERK_LIMIT, service.value(sheet, Setting.CLERK_LIMIT).orElse(null));
        values.put(Setting.POT, service.value(sheet, Setting.POT).orElse(null));
        values.put(Setting.CAP, service.value(sheet, Setting.CAP).orElse(null));
        values.put(Setting.ALERT_THRESHOLD, service.value(sheet, Setting.ALERT_THRESHOLD).orElse(null));
        values.put(Setting.PROOF_THRESHOLD, service.value(sheet, Setting.PROOF_THRESHOLD).orElse(null));
        values.put(Setting.NOTE_THRESHOLD, service.value(sheet, Setting.NOTE_THRESHOLD).orElse(null));
        values.put(Setting.REVIEW_THRESHOLD, service.value(sheet, Setting.REVIEW_THRESHOLD).orElse(null));
        values.put(Setting.FLOOR, service.value(sheet, Setting.FLOOR).orElse(Setting.DEFAULT_FLOOR));
        values.put(Setting.TERMS, service.value(sheet, Setting.TERMS).orElse(Setting.DEFAULT_TERMS));
        for (net.officefloor.hq.app.people.Grade g : net.officefloor.hq.app.people.GradeService.gradesOf(sheetGrades, sheet)) {
            values.put(Setting.termsOf(g), service.value(sheet, Setting.termsOf(g)).orElse(null));
            values.put(Setting.graceOf(g), service.value(sheet, Setting.graceOf(g)).orElse(null));
            values.put(Setting.proofThresholdOf(g), service.value(sheet, Setting.proofThresholdOf(g)).orElse(null));
            values.put(Setting.clerkLimitOf(g), service.value(sheet, Setting.clerkLimitOf(g)).orElse(null));
        }
        values.put(Setting.LATE_PCT, service.value(sheet, Setting.LATE_PCT).orElse(Setting.DEFAULT_LATE_PCT));
        values.put(Setting.ROUNDING, service.value(sheet, Setting.ROUNDING).orElse(null));
        values.put(Setting.POLICY_DATE, service.value(sheet, Setting.POLICY_DATE).orElse(null));
        values.put(Setting.PERIOD_NUMBERING_FROM, service.value(sheet, Setting.PERIOD_NUMBERING_FROM).orElse(null));
        values.put(Setting.GRACE_DAYS, service.value(sheet, Setting.GRACE_DAYS).orElse(null));
        values.put(Setting.ESCALATE_AFTER, service.value(sheet, Setting.ESCALATE_AFTER).orElse(null));
        values.put(Setting.MAX_OPEN, service.value(sheet, Setting.MAX_OPEN).orElse(null));
        values.put(Setting.REVIEW_SLA, service.value(sheet, Setting.REVIEW_SLA).orElse(null));
        values.put(Setting.PENDING_SLA, service.value(sheet, Setting.PENDING_SLA).orElse(null));
        values.put(Setting.SCORE_MID, service.value(sheet, Setting.SCORE_MID).orElse(null));
        values.put(Setting.SCORE_HIGH, service.value(sheet, Setting.SCORE_HIGH).orElse(null));
        values.put(Setting.SCORE_LOG, service.value(sheet, Setting.SCORE_LOG).orElse(null));
        values.put(Setting.ENTRY_DATE, service.value(sheet, Setting.ENTRY_DATE).orElse(null));
        values.put(Setting.FISCAL_START_MONTH,
                service.value(sheet, Setting.FISCAL_START_MONTH).orElse(Setting.DEFAULT_FISCAL_START_MONTH));
        values.put(Setting.PROOF_KINDS, service.value(sheet, Setting.PROOF_KINDS).orElse(null));
        values.put(Setting.PARENT, service.value(sheet, Setting.PARENT).orElse(null));
        values.put(Setting.DEFAULT_GRADE, service.value(sheet, Setting.DEFAULT_GRADE).orElse(null));
        for (String action : Setting.PERM_ACTIONS) {
            values.put(Setting.permOf(action), service.value(sheet, Setting.permOf(action)).orElse(null));
        }
        Map<String, List<DatedView>> dated = new TreeMap<>();
        for (DatedSetting d : service.history(sheet)) {
            dated.computeIfAbsent(d.getKey(), k -> new java.util.ArrayList<>())
                    .add(new DatedView(d.getFromDate().toString(), d.getValue()));
        }
        List<PolicyView> policy = service.policyVersions(sheet).stream()
                .map(v -> new PolicyView(v.getNumber(), v.getFromDate() == null ? null : v.getFromDate().toString(),
                        v.getKey(), v.getValue()))
                .toList();
        return new SettingsView(values, dated, policy);
    }

    @PutMapping("/settings/{key}")
    public SettingsView set(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable String key,
                            @Valid @RequestBody SettingForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        if (!Setting.CLERK_LIMIT.equals(key) && !Setting.POT.equals(key) && !Setting.CAP.equals(key) && !Setting.ALERT_THRESHOLD.equals(key) && !Setting.PROOF_THRESHOLD.equals(key) && !Setting.NOTE_THRESHOLD.equals(key) && !Setting.REVIEW_THRESHOLD.equals(key) && !Setting.FLOOR.equals(key) && !Setting.TERMS.equals(key)
                && !Setting.LATE_PCT.equals(key) && !Setting.POLICY_DATE.equals(key) && !Setting.ROUNDING.equals(key)
                && !Setting.PERIOD_NUMBERING_FROM.equals(key) && !Setting.GRACE_DAYS.equals(key) && !Setting.ESCALATE_AFTER.equals(key) && !Setting.MAX_OPEN.equals(key) && !Setting.REVIEW_SLA.equals(key) && !Setting.PENDING_SLA.equals(key) && !Setting.SCORE_MID.equals(key) && !Setting.SCORE_HIGH.equals(key) && !Setting.SCORE_LOG.equals(key) && !Setting.ENTRY_DATE.equals(key) && !Setting.FISCAL_START_MONTH.equals(key) && !Setting.PARENT.equals(key) && !Setting.PROOF_KINDS.equals(key) && !Setting.DEFAULT_GRADE.equals(key) && !Setting.isGradeTerms(key) && !Setting.isGradeGrace(key) && !Setting.isGradeProofThreshold(key) && !Setting.isGradeClerkLimit(key) && !Setting.isPerm(key)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such setting");
        }
        String raw = body.value() == null ? "" : body.value().trim();
        String rawFrom = body.from() == null ? "" : body.from().trim();
        LocalDate from = null;
        if (!rawFrom.isEmpty()) {
            if (!Setting.isDated(key)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the setting is not dated");
            try {
                from = LocalDate.parse(rawFrom);
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a from-date is a date");
            }
        }
        // the parent is a sheet id (one that has been loaded, not this sheet nor one under it), or blank (none)
        if (Setting.PARENT.equals(key)) {
            if (!raw.isEmpty() && !raw.matches(ID)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a sheet id");
            service.setParent(sheet, user, raw.isEmpty() ? null : raw);
            return settings(sheet, session);
        }
        // the rounding mode is half-up or half-even, or blank (none: the policy date decides)
        if (Setting.ROUNDING.equals(key)) {
            if (!raw.isEmpty() && !Setting.HALF_UP.equals(raw) && !Setting.HALF_EVEN.equals(raw)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the rounding mode is half-up or half-even");
            }
            service.set(sheet, user, key, raw.isEmpty() ? null : raw, from);
            return settings(sheet, session);
        }
        // the default grade is one of the grades, or blank (A)
        if (Setting.DEFAULT_GRADE.equals(key)) {
            if (!raw.isEmpty() && net.officefloor.hq.app.people.GradeService.gradesOf(sheetGrades, sheet).stream().noneMatch(g -> g.name().equals(raw))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the default grade is one of the grades");
            }
            service.set(sheet, user, key, raw.isEmpty() ? null : raw, from);
            return settings(sheet, session);
        }
        // the terms are always a whole number of days
        if (Setting.TERMS.equals(key)) {
            if (!raw.matches(DAYS)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the terms are a number of days");
            service.set(sheet, user, key, String.valueOf(Integer.parseInt(raw)), from);
            return settings(sheet, session);
        }
        // the grace days are a whole number of days, or blank (off)
        if (Setting.GRACE_DAYS.equals(key)) {
            if (!raw.isEmpty() && !raw.matches(DAYS)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the grace days are a number of days");
            }
            service.set(sheet, user, key, raw.isEmpty() ? null : String.valueOf(Integer.parseInt(raw)), from);
            return settings(sheet, session);
        }
        // the escalation gap is a whole number of days, or blank (off)
        if (Setting.ESCALATE_AFTER.equals(key)) {
            if (!raw.isEmpty() && !raw.matches(DAYS)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the escalation gap is a number of days");
            }
            service.set(sheet, user, key, raw.isEmpty() ? null : String.valueOf(Integer.parseInt(raw)), from);
            return settings(sheet, session);
        }
        // the maximum open claims is a whole number, or blank (none)
        if (Setting.MAX_OPEN.equals(key)) {
            if (!raw.isEmpty() && !raw.matches(DAYS)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the maximum open claims is a whole number");
            }
            service.set(sheet, user, key, raw.isEmpty() ? null : String.valueOf(Integer.parseInt(raw)), from);
            return settings(sheet, session);
        }
        // the review SLA is a whole number of days, or blank (none)
        if (Setting.REVIEW_SLA.equals(key)) {
            if (!raw.isEmpty() && !raw.matches(DAYS)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the review SLA is a number of days");
            }
            service.set(sheet, user, key, raw.isEmpty() ? null : String.valueOf(Integer.parseInt(raw)), from);
            return settings(sheet, session);
        }
        // the pending SLA is a whole number of days, or blank (none)
        if (Setting.PENDING_SLA.equals(key)) {
            if (!raw.isEmpty() && !raw.matches(DAYS)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the pending SLA is a number of days");
            }
            service.set(sheet, user, key, raw.isEmpty() ? null : String.valueOf(Integer.parseInt(raw)), from);
            return settings(sheet, session);
        }
        // a score threshold is a whole number (it may be negative), or blank (no band)
        if (Setting.SCORE_MID.equals(key) || Setting.SCORE_HIGH.equals(key)) {
            if (!raw.isEmpty() && !raw.matches(SCORE)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a score threshold is a whole number");
            }
            service.set(sheet, user, key, raw.isEmpty() ? null : String.valueOf(Integer.parseInt(raw)), from);
            return settings(sheet, session);
        }
        // the score log is on, or blank (off)
        if (Setting.SCORE_LOG.equals(key)) {
            if (!raw.isEmpty() && !raw.equals("on")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the score log is on or blank");
            }
            service.set(sheet, user, key, raw.isEmpty() ? null : raw, from);
            return settings(sheet, session);
        }
        // the fiscal year start month is always a month number, 1 to 12
        if (Setting.FISCAL_START_MONTH.equals(key)) {
            int month = raw.matches("\\d{1,2}") ? Integer.parseInt(raw) : 0;
            if (month < 1 || month > 12) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the fiscal year start month is 1 to 12");
            }
            service.set(sheet, user, key, String.valueOf(month), from);
            return settings(sheet, session);
        }
        // a grade's terms are a whole number of days, or blank (the sheet's terms); a grade's grace likewise (blank: none)
        if (Setting.isGradeTerms(key) || Setting.isGradeGrace(key)) {
            if (!raw.isEmpty() && !raw.matches(DAYS)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the terms are a number of days");
            }
            service.set(sheet, user, key, raw.isEmpty() ? null : String.valueOf(Integer.parseInt(raw)), from);
            return settings(sheet, session);
        }
        // the policy date is a date, or blank (the sheet's today); period numbering from and the entry date are each a
        // date, or blank (off)
        if (Setting.POLICY_DATE.equals(key) || Setting.PERIOD_NUMBERING_FROM.equals(key) || Setting.ENTRY_DATE.equals(key)) {
            String date = null;
            if (!raw.isEmpty()) {
                try {
                    date = LocalDate.parse(raw).toString();
                } catch (DateTimeParseException e) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the setting is a date");
                }
            }
            service.set(sheet, user, key, date, from);
            return settings(sheet, session);
        }
        // an action's permission is a comma separated list of roles (clerk, steward), or blank (the standing rule)
        if (Setting.isPerm(key)) {
            java.util.LinkedHashSet<String> roles = new java.util.LinkedHashSet<>();
            if (!raw.isEmpty()) {
                for (String part : raw.split(",", -1)) {
                    String label = part.trim();
                    if (Role.of(label).isEmpty()) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a permission lists roles: clerk, steward");
                    }
                    roles.add(label);
                }
            }
            service.set(sheet, user, key, roles.isEmpty() ? null : String.join(",", roles), from);
            return settings(sheet, session);
        }
        // the proof kinds are a comma separated list of proof kinds (receipt, photo), or blank (none)
        if (Setting.PROOF_KINDS.equals(key)) {
            java.util.LinkedHashSet<String> kinds = new java.util.LinkedHashSet<>();
            if (!raw.isEmpty()) {
                for (String part : raw.split(",", -1)) {
                    String label = part.trim();
                    if (net.officefloor.hq.app.claims.ProofKind.of(label).isEmpty()) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the proof kinds list kinds: receipt, photo");
                    }
                    kinds.add(label);
                }
            }
            service.set(sheet, user, key, kinds.isEmpty() ? null : String.join(",", kinds), from);
            return settings(sheet, session);
        }
        // the floor always has a value: an amount with up to two decimals
        if (Setting.FLOOR.equals(key) && raw.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the floor is an amount");
        }
        // the late percent always has a value: a percent with up to two decimals
        if (Setting.LATE_PCT.equals(key)) {
            if (!raw.matches(PERCENT)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the late percent is a percent");
            service.set(sheet, user, key, new BigDecimal(raw).setScale(2, RoundingMode.UNNECESSARY).toPlainString(), from);
            return settings(sheet, session);
        }
        String value = null;
        if (!raw.isEmpty()) {
            if (!raw.matches(AMOUNT)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not an amount");
            value = new BigDecimal(raw).setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        }
        service.set(sheet, user, key, value, from);
        return settings(sheet, session);
    }

    @GetMapping("/roles")
    public List<RoleView> roles(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.roles(sheet).stream().map(RoleView::of).toList();
    }

    /** The signed-in user's role on the sheet: clerk, steward or viewer (a steward while a delegation covers the sheet's
     *  today). As of a date, the role they had then. */
    public record MyRoleView(String role) {}

    @GetMapping("/my-role")
    public MyRoleView myRole(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        String user = CurrentUser.require(session);
        return new MyRoleView(service.roleOf(sheet, user).label());
    }

    @PutMapping("/roles")
    public RoleView setRole(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody RoleForm body,
                            HttpSession session) {
        String user = CurrentUser.require(session);
        Role role = Role.of(body.role().trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "a role is clerk, steward, viewer or restricted"));
        return RoleView.of(service.setRole(sheet, user, body.user().trim(), role));
    }

    @GetMapping("/delegations")
    public List<DelegationView> delegations(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.delegations(sheet).stream().map(DelegationView::of).toList();
    }

    @PostMapping("/delegations")
    public DelegationView delegate(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody DelegateForm body,
                                   HttpSession session) {
        String user = CurrentUser.require(session);
        return DelegationView.of(service.delegate(sheet, user, body.user().trim(), date(body.from()), date(body.to())));
    }

    /** A date as given (blank: null, the sheet's today). */
    private static LocalDate date(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a date is YYYY-MM-DD");
        }
    }
}
