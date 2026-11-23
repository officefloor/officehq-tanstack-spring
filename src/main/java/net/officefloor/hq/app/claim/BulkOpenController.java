package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class BulkOpenController {

    /** The selected claims to open, by id. */
    public record BulkOpenRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids) {
    }

    /** The selected claims to move, by id, and the person to move them to. */
    public record BulkReassignRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids, @NotNull Long personId) {
    }

    /** The selected claims to re-date, by id, and the new date. */
    public record BulkRedateRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids, @NotNull LocalDate date) {
    }

    /** The selected claims to void, by id, and the void reason (null when none is chosen). */
    public record BulkVoidRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids, @Size(max = 200) String reason) {
    }

    private final BulkOpenService service;

    public BulkOpenController(BulkOpenService service) {
        this.service = service;
    }

    /** Open every selected claim that can be opened; answers how many were opened and refused. */
    @PostMapping("/claims/bulk-open")
    public BulkOpenService.Result open(@PathVariable String sheetId, @Valid @RequestBody BulkOpenRequest request) {
        return service.open(sheetId.trim(), request.user().trim(), request.ids());
    }

    /** Settle all the selected claims, or none if any is refused; answers how many were settled and refused. */
    @PostMapping("/claims/bulk-settle")
    public BulkOpenService.SettleResult settle(@PathVariable String sheetId,
            @Valid @RequestBody BulkOpenRequest request) {
        return service.settle(sheetId.trim(), request.user().trim(), request.ids());
    }

    /** Move every selected claim that can be moved to the chosen person; answers how many were
     *  moved and refused. */
    @PostMapping("/claims/bulk-reassign")
    public BulkOpenService.ReassignResult reassign(@PathVariable String sheetId,
            @Valid @RequestBody BulkReassignRequest request) {
        return service.reassign(sheetId.trim(), request.user().trim(), request.ids(), request.personId());
    }

    /** Re-date every selected claim that can be re-dated; answers how many were re-dated and refused. */
    @PostMapping("/claims/bulk-redate")
    public BulkOpenService.RedateResult redate(@PathVariable String sheetId,
            @Valid @RequestBody BulkRedateRequest request) {
        return service.redate(sheetId.trim(), request.user().trim(), request.ids(), request.date());
    }

    /** Void every selected claim that can be voided; answers how many were voided and refused. */
    @PostMapping("/claims/bulk-void")
    public BulkOpenService.VoidResult voidAll(@PathVariable String sheetId,
            @Valid @RequestBody BulkVoidRequest request) {
        return service.voidAll(sheetId.trim(), request.user().trim(), request.ids(), request.reason());
    }
}
