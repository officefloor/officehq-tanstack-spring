package net.officefloor.hq.app.access;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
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

    /** The sheet's settings; a blank value is unset. */
    public record SettingsView(String clerkLimit) {
        static SettingsView of(BigDecimal limit) {
            return new SettingsView(limit == null ? "" : limit.setScale(2).toPlainString());
        }
    }

    private final AccessService service;

    public AccessController(AccessService service) {
        this.service = service;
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
        return SettingsView.of(service.clerkLimit(sheet));
    }

    @PutMapping("/settings/clerk-limit")
    public SettingsView setClerkLimit(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ClerkLimitRequest request) {
        String v = request.value();
        return SettingsView.of(service.setClerkLimit(sheet, request.user(), v.isEmpty() ? null : new BigDecimal(v)));
    }
}
