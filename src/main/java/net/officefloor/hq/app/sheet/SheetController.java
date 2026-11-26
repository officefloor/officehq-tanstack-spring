package net.officefloor.hq.app.sheet;

import net.officefloor.hq.app.role.RoleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Load a sheet by its id (an id never used before starts an empty sheet), and set its today. */
@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    public record LoadSheet(
            @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @NotBlank @Size(max = 100) String user) {}

    public record SetToday(@NotNull LocalDate today, @NotBlank @Size(max = 100) String user) {}

    public record Archive(@NotBlank @Size(max = 100) String user) {}

    /** Clone the sheet to {@code to}, an id never used. */
    public record CloneSheet(
            @NotBlank @Size(max = 100) @Pattern(regexp = "\\s*[A-Za-z0-9_.-]+\\s*") String to,
            @NotBlank @Size(max = 100) String user) {}

    /**
     * The sheet; {@code lastSettleBatch} the number of its last settle batch (null: none yet);
     * {@code parent} its parent sheet's id (null: none).
     */
    public record SheetView(String id, LocalDate today, boolean archived, Integer lastSettleBatch, String parent) {
        static SheetView of(Sheet sheet) {
            return new SheetView(sheet.getId(), sheet.getToday(), sheet.isArchived(), sheet.getLastSettleBatch(),
                    sheet.getParentId());
        }
    }

    private final SheetService service;

    private final net.officefloor.hq.app.period.TodayService todayService;

    private final RoleService roles;

    private final SheetCloneService cloner;

    public SheetController(SheetService service, RoleService roles, net.officefloor.hq.app.period.TodayService todayService,
                           SheetCloneService cloner) {
        this.cloner = cloner;
        this.todayService = todayService;
        this.roles = roles;
        this.service = service;
    }

    @PostMapping("/load")
    public SheetView load(@Valid @RequestBody LoadSheet request) {
        return SheetView.of(service.load(request.id(), request.user().trim()));
    }

    @GetMapping("/{id}")
    public SheetView get(@PathVariable String id) {
        return SheetView.of(service.get(id));
    }

    /** The ids of the sheet's descendants (children, their children, ...); see {@link SheetService#descendants}. */
    @GetMapping("/{id}/descendants")
    public java.util.List<String> descendants(@PathVariable String id) {
        return service.descendants(id);
    }

    /** The other sheets of the sheet's whole tree, by sheet id; see {@link SheetService#otherTreeSheets}. */
    @GetMapping("/{id}/tree")
    public java.util.List<String> tree(@PathVariable String id) {
        return service.otherTreeSheets(id);
    }

    @PutMapping("/{id}/today")
    public SheetView setToday(@PathVariable String id, @Valid @RequestBody SetToday request) {
        roles.requireEditor(id, request.user());
        roles.requireAllowed(id, request.user(), "today");
        return SheetView.of(todayService.setToday(id, request.user().trim(), request.today()));
    }

    /** A steward archives the sheet (see {@link RoleService#archive}). */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable String id, @Valid @RequestBody Archive request) {
        roles.archive(id, request.user());
        return SheetView.of(service.get(id));
    }

    /** A steward clones the sheet to an id never used (see {@link SheetCloneService#cloneTo}); answers the clone. */
    @PostMapping("/{id}/clone")
    public SheetView cloneSheet(@PathVariable String id, @Valid @RequestBody CloneSheet request) {
        return SheetView.of(cloner.cloneTo(id, request.user(), request.to()));
    }

    /** Two clones to the same id at once: the second finds it used. */
    @org.springframework.web.bind.annotation.ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CONFLICT)
    public void raced() {}
}
