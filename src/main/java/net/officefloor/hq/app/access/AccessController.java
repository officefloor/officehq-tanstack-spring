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
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class AccessController {

    /** A role as entered: clerk or steward. */
    public record RoleRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "clerk|steward") String role) {
    }

    public record RoleView(String user, String role) {
        static RoleView of(SheetRole r) {
            return new RoleView(r.getUserName(), r.getRole().name());
        }
    }

    /** The clerk limit as entered: blank for no limit, else 0.00 or more with up to two decimals. */
    public record ClerkLimitRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,12}(\\.\\d{1,2})?") String value) {
    }

    /** The floor as entered: 0.00 or more with up to two decimals. */
    public record FloorRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\d{1,12}(\\.\\d{1,2})?") String value) {
    }

    /** The cap as entered: blank for no cap, else 0.00 or more with up to two decimals. */
    public record CapRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{1,12}(\\.\\d{1,2})?") String value) {
    }

    /** The terms as entered: a whole number of days, 0 to 9999. */
    public record TermsRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\d{1,4}") String value) {
    }

    /** The late percent as entered: 0.00 or more with up to two decimals. */
    public record LatePctRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\d{1,10}(\\.\\d{1,2})?") String value) {
    }

    /** The policy date as entered: blank for the sheet's today, else a date (yyyy-mm-dd). */
    public record PolicyDateRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String value) {
    }

    /** The period numbering from-date as entered: blank for off, else a date (yyyy-mm-dd). */
    public record PeriodNumberingFromRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "|\\d{4}-\\d{2}-\\d{2}") String value) {
    }

    /** The sheet's settings; a blank clerk limit is unset, a blank policy date is the sheet's today. Terms are in days. */
    public record SettingsView(String clerkLimit, String floor, String terms, String latePct, String policyDate,
            String periodNumberingFrom, Map<String, String> gradeTerms, String cap) {
        static SettingsView of(BigDecimal limit, BigDecimal floor, int terms, BigDecimal latePct,
                LocalDate policyDate, LocalDate periodNumberingFrom, Map<Grade, Integer> gradeTerms, BigDecimal cap) {
            Map<String, String> byGrade = new LinkedHashMap<>();
            gradeTerms.forEach((g, t) -> byGrade.put(g.name(), Integer.toString(t)));
            return new SettingsView(limit == null ? "" : limit.setScale(2).toPlainString(),
                    floor.setScale(2).toPlainString(), Integer.toString(terms),
                    latePct.setScale(2).toPlainString(), policyDate == null ? "" : policyDate.toString(),
                    periodNumberingFrom == null ? "" : periodNumberingFrom.toString(), byGrade,
                    cap == null ? "" : cap.setScale(2).toPlainString());
        }
    }

    private final AccessService service;
    private final RollupService rollup;

    public AccessController(AccessService service, RollupService rollup) {
        this.service = service;
        this.rollup = rollup;
    }

    private SettingsView settingsOf(String sheet) {
        return SettingsView.of(service.clerkLimit(sheet), service.floor(sheet), service.terms(sheet),
                service.latePct(sheet), service.policyDate(sheet), service.periodNumberingFrom(sheet), service.termsByGrade(sheet),
                service.cap(sheet));
    }

    @GetMapping("/roles")
    public List<RoleView> roles(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.roles(sheet).stream().map(RoleView::of).toList();
    }

    @PutMapping("/roles/{name}")
    public RoleView setRole(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name, @RequestBody @Valid RoleRequest request) {
        return RoleView.of(service.setRole(sheet, request.user(), name, Role.valueOf(request.role())));
    }

    @GetMapping("/settings")
    public SettingsView settings(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return settingsOf(sheet);
    }

    @PutMapping("/settings/clerk-limit")
    public SettingsView setClerkLimit(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ClerkLimitRequest request) {
        String v = request.value();
        service.setClerkLimit(sheet, request.user(), v.isEmpty() ? null : new BigDecimal(v));
        return settingsOf(sheet);
    }

    /** Sets the floor; every live due moves with it, so the change is followed by its rollup. */
    @PutMapping("/settings/floor")
    public SettingsView setFloor(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid FloorRequest request) {
        rollup.change(sheet, request.user(), () -> service.setFloor(sheet, request.user(), new BigDecimal(request.value())));
        return settingsOf(sheet);
    }

    /** Sets the cap (blank: none); it bounds every person's due-total, so the change is followed by its rollup. */
    @PutMapping("/settings/cap")
    public SettingsView setCap(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid CapRequest request) {
        String v = request.value();
        rollup.change(sheet, request.user(), () -> service.setCap(sheet, request.user(), v.isEmpty() ? null : new BigDecimal(v)));
        return settingsOf(sheet);
    }

    /** Sets the sheet's terms; they fix the due-by of claims created from now on whose grade has no terms of its own. */
    @PutMapping("/settings/terms")
    public SettingsView setTerms(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid TermsRequest request) {
        service.setTerms(sheet, request.user(), Integer.parseInt(request.value()));
        return settingsOf(sheet);
    }

    /** Sets a grade's own terms; they fix the due-by of the grade's claims created from now on. */
    @PutMapping("/settings/terms/{grade}")
    public SettingsView setGradeTerms(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable Grade grade, @RequestBody @Valid TermsRequest request) {
        service.setTerms(sheet, request.user(), grade, Integer.parseInt(request.value()));
        return settingsOf(sheet);
    }

    /** Sets the late percent; it moves every overdue claim's due, so the change is followed by its rollup. */
    @PutMapping("/settings/late-pct")
    public SettingsView setLatePct(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid LatePctRequest request) {
        rollup.change(sheet, request.user(),
                () -> service.setLatePct(sheet, request.user(), new BigDecimal(request.value())));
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

    /** Sets the period numbering from-date; it moves no figure, only how claims opened later are numbered. */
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
}
