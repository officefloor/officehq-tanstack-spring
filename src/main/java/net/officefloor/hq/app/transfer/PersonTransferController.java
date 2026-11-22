package net.officefloor.hq.app.transfer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import net.officefloor.hq.app.asof.SnapshotService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/people")
@Validated
public class PersonTransferController {

    /** A transfer: who makes it, and the id of the sheet the person goes to. */
    public record TransferRequest(@NotBlank @Size(max = 100) String user, @Size(max = 100) String to) {
    }

    private final PersonTransferService service;
    private final RollupService rollup;
    private final SnapshotService snapshots;

    public PersonTransferController(PersonTransferService service, RollupService rollup,
            SnapshotService snapshots) {
        this.service = service;
        this.rollup = rollup;
        this.snapshots = snapshots;
    }

    /**
     * Transfers the person to another sheet. Both sheets' figures are followed: the other sheet's
     * rollup lines come after its PERSON_TRANSFERRED line, this sheet's after its own. Both sheets
     * are kept as they then stand for the as-of view.
     */
    @PostMapping("/{id}/transfer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transfer(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid TransferRequest request) {
        String to = service.checkTarget(sheet, request.user(), id, request.to());
        rollup.change(sheet, request.user(), () -> rollup.change(to, request.user(),
                () -> service.transfer(sheet, request.user(), id, to)));
        // this sheet is kept as it now stands by the as-of filter; the other sheet changed too
        snapshots.take(to, snapshots.today(to));
    }

    /** Who undoes a transfer. */
    public record UndoRequest(@NotBlank @Size(max = 100) String user) {
    }

    /**
     * Undoes the transfer that brought the person to this sheet: they are transferred back to the
     * sheet they came from exactly as a transfer does (with its lines on both sheets), then this
     * sheet writes PERSON_TRANSFER_UNDONE name=<name> to=<sheet id>, followed by its figures.
     * Refused for anyone but a steward, a person who did not arrive by transfer, or on any sheet-today
     * after the one they arrived on.
     */
    @PostMapping("/{id}/transfer-undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undo(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid UndoRequest request) {
        PersonTransferService.Undo undo = service.checkUndo(sheet, request.user(), id);
        String to = undo.to();
        rollup.change(sheet, request.user(), () -> {
            rollup.change(sheet, request.user(), () -> rollup.change(to, request.user(),
                    () -> service.transfer(sheet, request.user(), id, to)));
            service.recordUndone(sheet, request.user(), undo);
            return null;
        });
        snapshots.take(to, snapshots.today(to));
    }
}
