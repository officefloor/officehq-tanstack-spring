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

    /** The sheet's settings as the screen shows them: the clerk limit with two decimals (null: no limit). */
    public record SettingsView(String clerkLimit, String floor, int terms, String latePct, LocalDate policyDate,
            LocalDate periodNumberingFrom, java.util.Map<String, Integer> gradeTerms, String cap) {
        static SettingsView of(Sheet s) {
            return new SettingsView(s.getClerkLimit() == null ? null : s.getClerkLimit().setScale(2).toPlainString(),
                    s.getFloor().setScale(2).toPlainString(), s.getTerms(), s.getLatePct().setScale(2).toPlainString(),
                    s.getPolicyDate(), s.getPeriodNumberingFrom(), new java.util.TreeMap<>(s.getGradeTerms()),
                    s.getCap() == null ? null : s.getCap().setScale(2).toPlainString());
        }
    }

    /** A clerk limit: 0.00 or more with up to two decimals; null for no limit. */
    public record ClerkLimitRequest(@DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value) {}

    /** A floor: 0.00 or more with up to two decimals. */
    public record FloorRequest(@NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value) {}

    /** A cap: 0.00 or more with up to two decimals; null for no cap. */
    public record CapRequest(@DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal value) {}

    /** Terms: a whole number of days, 0 or more. */
    public record TermsRequest(@NotNull @Min(0) @Max(36500) Integer value) {}

    /** A late percent: 0.00 or more with up to two decimals. */
    public record LatePctRequest(@NotNull @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal value) {}

    /** A rounding policy date; null for blank (the sheet's today). */
    public record PolicyDateRequest(LocalDate value) {}

    /** A period-numbering-from date; null for blank (off). */
    public record PeriodNumberingFromRequest(LocalDate value) {}

    public record RoleView(String user, String role) {
        static RoleView of(SheetRole r) {
            return new RoleView(r.getUserName(), r.getRole());
        }
    }

    public record RoleRequest(@NotNull @Pattern(regexp = "clerk|steward") String role) {}

    private final RoleService service;
    private final SheetService sheets;

    public RoleController(RoleService service, SheetService sheets) {
        this.service = service;
        this.sheets = sheets;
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
        return SettingsView.of(service.setClerkLimit(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/floor")
    public SettingsView setFloor(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid FloorRequest body) {
        return SettingsView.of(service.setFloor(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/cap")
    public SettingsView setCap(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid CapRequest body) {
        return SettingsView.of(service.setCap(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/terms")
    public SettingsView setTerms(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid TermsRequest body) {
        return SettingsView.of(service.setTerms(sheetId, user.trim(), body.value()));
    }

    @PutMapping("/settings/terms/{grade}")
    public SettingsView setGradeTerms(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable @NotNull @Pattern(regexp = "[ABC]") String grade,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid TermsRequest body) {
        return SettingsView.of(service.setGradeTerms(sheetId, user.trim(), grade, body.value()));
    }

    @PutMapping("/settings/late-pct")
    public SettingsView setLatePct(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid LatePctRequest body) {
        return SettingsView.of(service.setLatePct(sheetId, user.trim(), body.value()));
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
}
