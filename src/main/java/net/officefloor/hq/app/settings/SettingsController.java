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
import java.util.List;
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

    /** A role as the form submits it: clerk or steward. */
    public record RoleRequest(@NotBlank String role) {
    }

    /** The sheet's settings; clerkLimit carries two decimals, null for no limit; floor carries two
     *  decimals; terms is the days after a claim's date it is due by; latePct carries two decimals;
     *  policyDate is yyyy-MM-dd, null when blank (the sheet's today); periodNumberingFrom is
     *  yyyy-MM-dd, null when blank (off). */
    public record SettingsView(String clerkLimit, String floor, int terms, String latePct, String policyDate,
            String periodNumberingFrom) {
    }

    /**
     * Settings as the form submits them: a clerk limit (0.00 or more, up to two decimals), or null for
     * none — left as it is when keepClerkLimit is true; and a floor (0.00 or more, up to two decimals),
     * left as it is when null; and terms (whole days, 0 or more), left as they are when null; and a
     * late percent (0.00 or more, up to two decimals), left as it is when null; and a policy date
     * (yyyy-MM-dd), or null for blank — changed only when changePolicyDate is true; and a period
     * numbering from-date (yyyy-MM-dd), or null for blank (off) — changed only when
     * changePeriodNumberingFrom is true.
     */
    public record SettingsRequest(@DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal clerkLimit,
            boolean keepClerkLimit,
            @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal floor,
            @Min(0) @Max(36500) Integer terms,
            @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal latePct,
            LocalDate policyDate, boolean changePolicyDate,
            LocalDate periodNumberingFrom, boolean changePeriodNumberingFrom) {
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

    /** Assign a role (clerk or steward) to a user name; any other role is refused (400). */
    @PutMapping("/roles/{name}")
    public RoleView setRole(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable @NotBlank @Size(max = 200) String name,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid @NotNull RoleRequest request) {
        Role role = Role.parse(request.role().trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "A role is clerk or steward"));
        return RoleView.of(service.setRole(sheetId, userOf(user), name.trim(), role));
    }

    @GetMapping("/settings")
    public SettingsView settings(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        String u = userOf(user);
        return view(service.clerkLimit(sheetId, u), service.floor(sheetId, u), service.terms(sheetId, u),
                service.latePct(sheetId, u), service.policyDate(sheetId, u), service.periodNumberingFrom(sheetId, u));
    }

    @PutMapping("/settings")
    public SettingsView save(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid @NotNull SettingsRequest request) {
        String u = userOf(user);
        Sheet saved = service.save(sheetId, u, !request.keepClerkLimit(), request.clerkLimit(), request.floor(),
                request.terms(), request.latePct(), request.changePolicyDate(), request.policyDate(),
                request.changePeriodNumberingFrom(), request.periodNumberingFrom());
        return view(saved.getClerkLimit(), saved.getFloor(), saved.getTerms(), saved.getLatePct(),
                saved.getPolicyDate(), saved.getPeriodNumberingFrom());
    }

    private static SettingsView view(BigDecimal limit, BigDecimal floor, int terms, BigDecimal latePct,
            LocalDate policyDate, LocalDate periodNumberingFrom) {
        return new SettingsView(limit == null ? null : limit.toPlainString(), floor.toPlainString(), terms,
                latePct.toPlainString(), policyDate == null ? null : policyDate.toString(),
                periodNumberingFrom == null ? null : periodNumberingFrom.toString());
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
