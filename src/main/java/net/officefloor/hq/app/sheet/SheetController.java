package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Loading a sheet by its id, and changing its today. The signed-in name comes in the {@code X-User} header. */
@RestController
@Validated
@RequestMapping("/api/sheets")
public class SheetController {

    /** {@code lastSettleBatch}: the number of the sheet's last settle batch; null when none. */
    /** {@code parent}: the parent sheet's id; null when none. */
    public record SheetView(String id, LocalDate today, boolean archived, Long lastSettleBatch, String parent) {
        static SheetView of(Sheet sheet) {
            return new SheetView(sheet.getId(), sheet.getToday(), sheet.isArchived(),
                    sheet.getLastSettleBatch() == 0 ? null : sheet.getLastSettleBatch(), sheet.getParent());
        }
    }

    public record TodayRequest(@NotNull LocalDate today) {}

    private final SheetService service;
    private final SheetArchiveService archive;

    public SheetController(SheetService service, SheetArchiveService archive) {
        this.service = service;
        this.archive = archive;
    }

    @net.officefloor.hq.app.role.ViewerPasses
    @PostMapping("/{id}/load")
    public SheetView load(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return SheetView.of(service.load(id, user.trim()));
    }

    /** The sheet as the store holds it (a read: an id never used starts an empty sheet, as loading does). */
    @org.springframework.web.bind.annotation.GetMapping("/{id}")
    public SheetView get(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return SheetView.of(service.load(id, user.trim()));
    }

    @PostMapping("/{id}/today")
    public SheetView setToday(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid TodayRequest body) {
        return SheetView.of(service.setToday(id, user.trim(), body.today()));
    }

    /** The sheet's descendants (its children, their children, and so on), each once. */
    @org.springframework.web.bind.annotation.GetMapping("/{id}/descendants")
    public java.util.List<SheetView> descendants(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.descendants(id).stream().map(SheetView::of).toList();
    }

    /** Archives the sheet: only a steward may, and only once. */
    @PostMapping("/{id}/archive")
    public SheetView archive(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return SheetView.of(archive.archive(id, user.trim()));
    }
}
