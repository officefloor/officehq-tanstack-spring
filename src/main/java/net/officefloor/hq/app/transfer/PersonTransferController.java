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
}
