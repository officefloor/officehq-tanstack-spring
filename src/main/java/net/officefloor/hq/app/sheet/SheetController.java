package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
@Validated
public class SheetController {

    /** The sheet: its today, its clerk limit (two decimals; null: no limit) and its floor (two decimals). */
    public record SheetView(String id, LocalDate today, String clerkLimit, String floor) {
        static SheetView of(Sheet s) {
            return new SheetView(s.getId(), s.getToday(),
                    s.getClerkLimit() == null ? null : s.getClerkLimit().setScale(2).toPlainString(),
                    s.getFloor().setScale(2).toPlainString());
        }
    }

    /** A setting's new value; for the clerk limit an amount of 0.00 or more, up to two decimals, or blank: no limit. */
    public record SettingForm(
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal limitValue() {
            return value == null || value.isBlank() ? null
                    : new BigDecimal(value.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    /** The floor's new value: an amount of 0.00 or more, up to two decimals. */
    public record FloorForm(
            @NotNull @Size(max = 30) @Pattern(regexp = "\\s*\\d{1,15}(\\.\\d{1,2})?\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal floorValue() {
            return new BigDecimal(value.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    public record SetToday(@NotNull LocalDate today, @NotBlank @Size(max = 100) String by) {
    }

    private final SheetService service;

    public SheetController(SheetService service) {
        this.service = service;
    }

    /** Load (and, the first time, start) the sheet with this id. */
    @PostMapping("/{id}/load")
    public SheetView load(@PathVariable @NotBlank @Size(max = 100) String id) {
        return SheetView.of(service.load(id.trim()));
    }

    /** The sheet as the store holds it now. */
    @GetMapping("/{id}")
    public SheetView get(@PathVariable @NotBlank @Size(max = 100) String id) {
        return SheetView.of(service.load(id.trim()));
    }

    /** Change the sheet's today. */
    @PutMapping("/{id}/today")
    public SheetView setToday(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SetToday body) {
        return SheetView.of(service.setToday(id.trim(), body.today(), body.by().trim()));
    }

    /** Change the sheet's clerk limit. */
    @PutMapping("/{id}/settings/clerk-limit")
    public SheetView setClerkLimit(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SettingForm body) {
        return SheetView.of(service.setClerkLimit(id.trim(), body.limitValue(), body.by().trim()));
    }

    /** Change the sheet's floor. */
    @PutMapping("/{id}/settings/floor")
    public SheetView setFloor(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody FloorForm body) {
        return SheetView.of(service.setFloor(id.trim(), body.floorValue(), body.by().trim()));
    }
}
