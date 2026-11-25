package net.officefloor.hq.app.setting;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Set;
import net.officefloor.hq.app.sheet.Sheet;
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

    /** The keys a save may name. */
    static final String CLERK_LIMIT = "clerk-limit";
    static final String FLOOR = "floor";

    /**
     * The settings as the form submits them. {@code keys} names the settings to save (when absent,
     * the clerk limit alone); the others are left as they are. The clerk limit is 0.00 or more
     * with at most two decimals, or null for no limit; the floor is 0.00 or more with at most two
     * decimals, and required when saved. Anything else is refused (400).
     */
    public record SettingsForm(
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal clerkLimit,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal floor,
            Set<@NotBlank String> keys,
            @NotBlank @Size(max = 100) String user) {

        Set<String> saved() {
            return keys == null ? Set.of(CLERK_LIMIT) : keys;
        }

        @AssertTrue(message = "only clerk-limit and floor can be saved")
        public boolean isKnownKeys() {
            return Set.of(CLERK_LIMIT, FLOOR).containsAll(saved());
        }

        @AssertTrue(message = "a saved floor needs a value")
        public boolean isFloorGiven() {
            return !saved().contains(FLOOR) || floor != null;
        }
    }

    /** The settings; {@code clerkLimit} is null when there is no limit. */
    public record SettingsView(String clerkLimit, String floor) {
        static SettingsView of(Sheet sheet) {
            return new SettingsView(
                    sheet.getClerkLimit() == null ? null : sheet.getClerkLimit().toPlainString(),
                    sheet.getFloor().toPlainString());
        }
    }

    private final SettingService service;

    public SettingController(SettingService service) {
        this.service = service;
    }

    @GetMapping
    public SettingsView get(@PathVariable String sheetId) {
        return SettingsView.of(service.get(sheetId));
    }

    @PutMapping
    public SettingsView save(@PathVariable String sheetId, @Valid @RequestBody SettingsForm form) {
        Set<String> keys = form.saved();
        return SettingsView.of(service.save(sheetId, form.user(), new SettingService.SettingsChange(
                keys.contains(CLERK_LIMIT), form.clerkLimit(), keys.contains(FLOOR), form.floor())));
    }
}
