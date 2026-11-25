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

    public record CloneRequest(@Size(max = 200) String to) {}

    /** {@code to}: the id of the clone made. */
    public record CloneView(String to) {}

    private final SheetService service;
    private final SheetArchiveService archive;
    private final SheetCloneService clones;
    private final net.officefloor.hq.app.asof.SheetHistory history;
    private final net.officefloor.hq.app.role.RoleService roles;

    public SheetController(SheetService service, SheetArchiveService archive, SheetCloneService clones,
            net.officefloor.hq.app.asof.SheetHistory history, net.officefloor.hq.app.role.RoleService roles) {
        this.roles = roles;
        this.service = service;
        this.archive = archive;
        this.clones = clones;
        this.history = history;
    }

    /** Clones the sheet to another id, never used before: only a steward may. */
    @PostMapping("/{id}/clone")
    public CloneView cloneSheet(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid CloneRequest body) {
        String to = clones.cloneSheet(id, user.trim(), body.to());
        // The clone as first made stands for every date before its first change in the as-of view.
        history.keep(to, true);
        return new CloneView(to);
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

    /** {@code exists}: whether a sheet with the id is held in the store. */
    public record ExistsView(boolean exists) {}

    /** Whether the sheet has been loaded (a read that never starts a sheet). */
    @org.springframework.web.bind.annotation.GetMapping("/{id}/exists")
    public ExistsView exists(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return new ExistsView(service.exists(id));
    }

    @PostMapping("/{id}/today")
    public SheetView setToday(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid TodayRequest body) {
        // The permission matrix's today entry: a role it does not allow is refused, nothing changed.
        roles.requireAllowed(service.load(id, user.trim()), user.trim(), "today");
        return SheetView.of(service.setToday(id, user.trim(), body.today()));
    }

    /** The sheet's descendants (its children, their children, and so on), each once. */
    @org.springframework.web.bind.annotation.GetMapping("/{id}/descendants")
    public java.util.List<SheetView> descendants(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.descendants(id).stream().map(SheetView::of).toList();
    }

    /** The other sheets of the sheet's tree (its ancestors and its descendants), each once, by id. */
    @org.springframework.web.bind.annotation.GetMapping("/{id}/tree")
    public java.util.List<SheetView> tree(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.treeSheets(id).stream().map(SheetView::of).toList();
    }

    /** Archives the sheet: only a steward may, and only once. */
    @PostMapping("/{id}/archive")
    public SheetView archive(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return SheetView.of(archive.archive(id, user.trim()));
    }
}
