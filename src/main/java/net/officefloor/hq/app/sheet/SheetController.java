package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingsService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;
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

    /** {@code lastBatch}: the number of the sheet's last settle batch, null while there has been none. */
    public record SheetView(String id, LocalDate today, boolean archived, Integer lastBatch) {
        static SheetView of(Sheet sheet) {
            return new SheetView(sheet.getId(), sheet.getToday(), sheet.isArchived(),
                    sheet.getLastSettleBatch() == 0 ? null : sheet.getLastSettleBatch());
        }
    }

    /** A new today for the sheet (ISO yyyy-MM-dd). */
    public record TodayRequest(@NotNull LocalDate today) {
    }

    /** The id of the sheet to clone this one to. */
    public record CloneRequest(String to) {
    }

    /** The id of the sheet a clone was made as. */
    public record CloneView(String to) {
    }

    private final SheetService service;
    private final CloneService cloner;
    private final PeriodService periods;
    private final SettingsService settings;
    private final ClaimService claims;
    private final CompareService comparer;

    public SheetController(SheetService service, PeriodService periods, SettingsService settings,
            ClaimService claims, CloneService cloner, CompareService comparer) {
        this.comparer = comparer;
        this.cloner = cloner;
        this.claims = claims;
        this.service = service;
        this.periods = periods;
        this.settings = settings;
    }

    /** Load a sheet by id; an id never used before starts an empty sheet. */
    @GetMapping("/{id}")
    public SheetView load(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return SheetView.of(service.load(id, userOf(user)));
    }

    /** Compare the sheet with another, one line per grade: grade, this sheet's summary due-total, the other's
     *  (0.00 for a grade the other has no one on); no lines when the other sheet does not exist. */
    @GetMapping("/{id}/compare/{other}")
    public List<String> compare(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id,
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String other) {
        return comparer.compare(id, other);
    }

    /** The ids of the sheet's descendants (its children, their children, ...); none for a sheet without children. */
    @GetMapping("/{id}/descendants")
    public List<String> descendants(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id) {
        return service.descendants(id);
    }

    /** Change the sheet's today. */
    @PutMapping("/{id}/today")
    public SheetView setToday(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid TodayRequest request) {
        settings.requireAllowed(id, userOf(user), "today", "Your role may not change the sheet's today.");
        boolean changes = !request.today().equals(service.today(id, userOf(user)));
        return SheetView.of(service.setToday(id, userOf(user), request.today(), () -> {
            periods.autoClose(id, userOf(user));
            // A new today ends every open claim editor: the locks they held are released.
            if (changes) {
                claims.releaseLocks(id);
            }
        }));
    }

    /** Archive the sheet: a steward only (403 for anyone else). */
    @PostMapping("/{id}/archive")
    public SheetView archive(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        if (settings.roleOf(id, userOf(user)) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can archive the sheet");
        }
        return SheetView.of(service.archive(id, userOf(user)));
    }

    /**
     * Clone the sheet to another, never-used id: a steward only (403 for anyone else; 409 when the
     * other sheet is not empty; 422 for a malformed id).
     */
    @PostMapping("/{id}/clone")
    public CloneView cloneSheet(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody CloneRequest request) {
        return new CloneView(cloner.cloneSheet(id, userOf(user), request.to()));
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
