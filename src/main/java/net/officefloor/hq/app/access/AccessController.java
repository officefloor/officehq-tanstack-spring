package net.officefloor.hq.app.access;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class AccessController {

    /** A role assigned to a user name: clerk or steward. */
    public record RoleRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 20) String role) {
    }

    public record RoleView(String user, String role) {
        static RoleView of(RoleAssignment a) {
            return new RoleView(a.getUser(), a.getRole().name());
        }
    }

    /** The settings to save, as entered; a setting left out (null) is left as it is. The clerk limit is
     *  a number 0.00 or more with up to two decimals, or blank for no limit; the floor a number 0.00
     *  or more with up to two decimals. */
    public record SettingsRequest(@NotBlank @Size(max = 200) String user,
            @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String clerkLimit,
            @Pattern(regexp = "\\s*\\d{1,15}(\\.\\d{1,2})?\\s*") String floor,
            @Pattern(regexp = "\\s*\\d{1,5}\\s*") String terms,
            @Pattern(regexp = "\\s*\\d{1,5}(\\.\\d{1,2})?\\s*") String latePct) {

        BigDecimal latePctValue() {
            return latePct == null ? null : new BigDecimal(latePct.trim()).setScale(2);
        }

        BigDecimal clerkLimitValue() {
            return clerkLimit == null || clerkLimit.isBlank() ? null : new BigDecimal(clerkLimit.trim()).setScale(2);
        }

        Integer termsValue() {
            return terms == null ? null : Integer.valueOf(terms.trim());
        }

        BigDecimal floorValue() {
            return floor == null ? null : new BigDecimal(floor.trim()).setScale(2);
        }
    }

    /** The sheet's settings: the clerk limit with two decimals (null for no limit) and the floor with
     *  two decimals, the terms in days and the late percent with two decimals. */
    public record SettingsView(String clerkLimit, String floor, String terms, String latePct) {
        static SettingsView of(BigDecimal clerkLimit, BigDecimal floor, int terms, BigDecimal latePct) {
            return new SettingsView(clerkLimit == null ? null : clerkLimit.setScale(2).toPlainString(),
                    floor.setScale(2).toPlainString(), Integer.toString(terms), latePct.setScale(2).toPlainString());
        }
    }

    private final AccessService service;

    public AccessController(AccessService service) {
        this.service = service;
    }

    @GetMapping("/roles")
    public List<RoleView> roles(@PathVariable String sheetId) {
        return service.roles(sheetId.trim()).stream().map(RoleView::of).toList();
    }

    @PutMapping("/roles")
    public RoleView setRole(@PathVariable String sheetId, @Valid @RequestBody RoleRequest request) {
        return RoleView.of(service.setRole(sheetId.trim(), request.user(), request.name(), request.role()));
    }

    @GetMapping("/settings")
    public SettingsView settings(@PathVariable String sheetId) {
        String id = sheetId.trim();
        return SettingsView.of(service.clerkLimit(id), service.floor(id), service.terms(id),
                service.latePct(id));
    }

    @PutMapping("/settings")
    public SettingsView saveSettings(@PathVariable String sheetId, @Valid @RequestBody SettingsRequest request) {
        String id = sheetId.trim();
        service.saveSettings(id, request.user(), request.clerkLimit() != null, request.clerkLimitValue(),
                request.floorValue(), request.termsValue(), request.latePctValue());
        return settings(id);
    }
}
