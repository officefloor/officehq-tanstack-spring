package net.officefloor.hq.app.access;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.sheet.Sheet;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class AccessController {

    /** Give {@code name} a role; {@code user} is who asks. */
    public record RoleRequest(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 20) String role,
            @NotBlank @Size(max = 200) String user) {
    }

    public record RoleView(String name, String role) {
        static RoleView of(SheetRole r) {
            return new RoleView(r.getUserName(), r.getRole().name());
        }
    }

    /**
     * The sheet's settings as the form sends them; a setting left out (null) is not changed. A blank
     * clerk limit means no limit; the floor is never blank; the terms are a whole number of days.
     */
    public record SettingsRequest(
            @Pattern(regexp = "\\s*(\\d{1,12}(\\.\\d{1,2})?)?\\s*") String clerkLimit,
            @Pattern(regexp = "\\s*\\d{1,12}(\\.\\d{1,2})?\\s*") String floor,
            @Pattern(regexp = "\\s*\\d{1,5}\\s*") String terms,
            @Pattern(regexp = "\\s*\\d{1,12}(\\.\\d{1,2})?\\s*") String latePct,
            @NotBlank @Size(max = 200) String user) {

        BigDecimal clerkLimitValue() {
            return clerkLimit == null || clerkLimit.isBlank() ? null : new BigDecimal(clerkLimit.strip()).setScale(2);
        }

        Integer termsValue() {
            return terms == null ? null : Integer.valueOf(terms.strip());
        }

        BigDecimal latePctValue() {
            return latePct == null ? null : new BigDecimal(latePct.strip()).setScale(2);
        }

        BigDecimal floorValue() {
            return floor == null ? null : new BigDecimal(floor.strip()).setScale(2);
        }
    }

    /** The sheet's settings; {@code clerkLimit} has two decimals, or is null for no limit; {@code floor} has two decimals; {@code terms} is in days; {@code latePct} has two decimals. */
    public record SettingsView(String clerkLimit, String floor, int terms, String latePct) {
        static SettingsView of(Sheet sheet) {
            BigDecimal limit = sheet.getClerkLimit();
            return new SettingsView(limit == null ? null : limit.setScale(2).toPlainString(),
                    sheet.getFloor().setScale(2).toPlainString(), sheet.getTerms(),
                    sheet.getLatePct().setScale(2).toPlainString());
        }
    }

    private final AccessService service;

    public AccessController(AccessService service) {
        this.service = service;
    }

    @GetMapping("/roles")
    public List<RoleView> roles(@PathVariable String sheetId) {
        return service.roles(sheetId).stream().map(RoleView::of).toList();
    }

    @PostMapping("/roles")
    public RoleView setRole(@PathVariable String sheetId, @Valid @RequestBody RoleRequest request) {
        return RoleView.of(service.setRole(sheetId, request.name(), request.role(), request.user()));
    }

    @GetMapping("/settings")
    public SettingsView settings(@PathVariable String sheetId) {
        return SettingsView.of(service.settings(sheetId));
    }

    @PostMapping("/settings")
    public SettingsView save(@PathVariable String sheetId, @Valid @RequestBody SettingsRequest request) {
        return SettingsView.of(service.saveSettings(sheetId, request.clerkLimit() != null, request.clerkLimitValue(),
                request.floorValue(), request.termsValue(), request.latePctValue(), request.user()));
    }
}
