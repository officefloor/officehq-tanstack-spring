package net.officefloor.hq.app.bulk;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.access.ViewerPasses;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class BulkReassignController {

    /** Who moves the claims, the ids of the claims selected, and the person they move to. */
    public record BulkReassignRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids, @NotNull Long toPersonId) {
    }

    private final BulkReassignService service;

    public BulkReassignController(BulkReassignService service) {
        this.service = service;
    }

    /** Moves each selected claim that can be moved to the person; reports how many were moved and refused. */
    @ViewerPasses
    @PostMapping("/claims/bulk-reassign")
    public BulkReassignService.Result reassign(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid BulkReassignRequest request) {
        return service.reassign(sheet, request.user(), request.ids(), request.toPersonId());
    }
}
