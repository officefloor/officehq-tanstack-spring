package net.officefloor.hq.app.sheetclone;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import net.officefloor.hq.app.asof.SnapshotService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class SheetCloneController {

    /** A clone: who makes it, and the id of the (never used) sheet it is made as. */
    public record CloneRequest(@NotBlank @Size(max = 100) String user, @Size(max = 100) String to) {
    }

    /** The clone made: its sheet id. */
    public record CloneView(String to) {
    }

    private final SheetCloneService service;
    private final SnapshotService snapshots;

    public SheetCloneController(SheetCloneService service, SnapshotService snapshots) {
        this.service = service;
        this.snapshots = snapshots;
    }

    /** Clones the sheet to another id (stewards only); the clone is kept as it starts for the as-of view. */
    @PostMapping("/clone")
    public CloneView cloneSheet(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid CloneRequest request) {
        String to = service.cloneSheet(sheet, request.user(), request.to());
        snapshots.take(to, snapshots.today(to));
        return new CloneView(to);
    }
}
