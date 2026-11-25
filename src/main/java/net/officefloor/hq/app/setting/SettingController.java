package net.officefloor.hq.app.setting;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's settings: read them, and save them. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/settings")
public class SettingController {

    /**
     * The settings as the form submits them: the clerk limit, 0.00 or more with at most two
     * decimals (else 400), or null for no limit.
     */
    public record SettingsForm(
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal clerkLimit,
            @NotBlank @Size(max = 100) String user) {}

    /** The settings; {@code clerkLimit} is null when there is no limit. */
    public record SettingsView(String clerkLimit) {
        static SettingsView of(BigDecimal clerkLimit) {
            return new SettingsView(clerkLimit == null ? null : clerkLimit.toPlainString());
        }
    }

    private final SettingService service;

    public SettingController(SettingService service) {
        this.service = service;
    }

    @GetMapping
    public SettingsView get(@PathVariable String sheetId) {
        return SettingsView.of(service.clerkLimit(sheetId));
    }

    @PutMapping
    public SettingsView save(@PathVariable String sheetId, @Valid @RequestBody SettingsForm form) {
        return SettingsView.of(service.setClerkLimit(sheetId, form.user(), form.clerkLimit()).getClerkLimit());
    }
}
