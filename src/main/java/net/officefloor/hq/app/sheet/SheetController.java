package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import net.officefloor.hq.app.period.PeriodCloseService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Action;
import net.officefloor.hq.app.access.PermissionRefusedException;
import net.officefloor.hq.app.access.ViewerPasses;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
@Validated
public class SheetController {

    public record LoadRequest(@NotBlank @Size(max = 100) String user) {
    }

    public record TodayRequest(@NotBlank @Size(max = 100) String user, @NotNull LocalDate today) {
    }

    public record ArchiveRequest(@NotBlank @Size(max = 100) String user) {
    }

    /** The sheet: its today, whether it is archived, and its parent sheet's id ('' when none). */
    public record SheetView(String id, LocalDate today, boolean archived, String parent) {
        static SheetView of(Sheet sheet) {
            return new SheetView(sheet.getId(), sheet.getToday(), sheet.isArchived(),
                    sheet.getParentId() == null ? "" : sheet.getParentId());
        }
    }

    private final SheetService service;
    private final RollupService rollup;
    private final PeriodCloseService closer;
    private final AccessService access;

    public SheetController(SheetService service, RollupService rollup, PeriodCloseService closer,
            AccessService access) {
        this.access = access;
        this.service = service;
        this.rollup = rollup;
        this.closer = closer;
    }

    /** Loads (or, the first time, starts) the sheet with this id. */
    @ViewerPasses
    @PostMapping("/{id}/load")
    public SheetView load(@PathVariable @NotBlank @Size(max = 100) String id,
            @RequestBody @Valid LoadRequest request) {
        return SheetView.of(service.load(id.trim(), request.user().trim()));
    }

    /** The sheet as the store holds it now (its today among it). */
    @GetMapping("/{id}")
    public SheetView get(@PathVariable @NotBlank @Size(max = 100) String id) {
        String parent = service.parent(id);
        return new SheetView(id, service.today(id), service.archived(id), parent == null ? "" : parent);
    }

    /**
     * Writes each person's due-total as it stood on the day being left (SNAPSHOT), changes the
     * sheet's today, then closes every open period past its grace days (when set),
     * before the rollup of the change.
     */
    @PostMapping("/{id}/today")
    public SheetView setToday(@PathVariable @NotBlank @Size(max = 100) String id,
            @RequestBody @Valid TodayRequest request) {
        if (!access.may(id, request.user(), Action.today)) {
            throw new PermissionRefusedException("Your role may not change the sheet's today");
        }
        return SheetView.of(rollup.change(id, request.user(), () -> {
            service.requireNotArchived(id);
            rollup.recordDueTotals(id, request.user());
            Sheet sheet = service.setToday(id, request.today());
            closer.autoClose(id, request.user());
            return sheet;
        }));
    }

    /** Archives the sheet (stewards only): everything stays visible, every change is refused. */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable @NotBlank @Size(max = 100) String id,
            @RequestBody @Valid ArchiveRequest request) {
        return SheetView.of(access.archive(id, request.user()));
    }
}
