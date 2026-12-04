package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import net.officefloor.hq.app.period.PeriodService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sheet endpoints. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets")
@Validated
public class SheetController {

    public record SheetView(String id, LocalDate today) {
        static SheetView of(Sheet sheet) {
            return new SheetView(sheet.getId(), sheet.getToday());
        }
    }

    /** A new today for the sheet (ISO yyyy-MM-dd). */
    public record TodayRequest(@NotNull LocalDate today) {
    }

    private final SheetService service;
    private final PeriodService periods;

    public SheetController(SheetService service, PeriodService periods) {
        this.service = service;
        this.periods = periods;
    }

    /** Load a sheet by id; an id never used before starts an empty sheet. */
    @GetMapping("/{id}")
    public SheetView load(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return SheetView.of(service.load(id, userOf(user)));
    }

    /** Change the sheet's today. */
    @PutMapping("/{id}/today")
    public SheetView setToday(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid TodayRequest request) {
        return SheetView.of(service.setToday(id, userOf(user), request.today(),
                () -> periods.autoClose(id, userOf(user))));
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
