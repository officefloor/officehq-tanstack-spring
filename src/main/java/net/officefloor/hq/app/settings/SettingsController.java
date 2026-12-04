package net.officefloor.hq.app.settings;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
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

/** A sheet's settings: roles and the clerk limit. The signed-in name travels in the X-User header. */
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

    /** The sheet's settings; clerkLimit carries two decimals, null for no limit. */
    public record SettingsView(String clerkLimit) {
    }

    /** Settings as the form submits them: a clerk limit (0.00 or more, up to two decimals), or null for none. */
    public record SettingsRequest(@DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal clerkLimit) {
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
        return view(service.clerkLimit(sheetId, userOf(user)));
    }

    @PutMapping("/settings")
    public SettingsView save(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid @NotNull SettingsRequest request) {
        return view(service.setClerkLimit(sheetId, userOf(user), request.clerkLimit()).getClerkLimit());
    }

    private static SettingsView view(BigDecimal limit) {
        return new SettingsView(limit == null ? null : limit.toPlainString());
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
