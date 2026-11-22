package net.officefloor.hq.app.bulk;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.access.ViewerPasses;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class BulkSettleController {

    /** Who settles the claims, and the ids of the claims selected. */
    public record BulkSettleRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids) {
    }

    /** The number of the sheet's last settle batch; null when there has been none. */
    public record BatchView(Integer batch) {
    }

    private final BulkSettleService service;

    public BulkSettleController(BulkSettleService service) {
        this.service = service;
    }

    /** The number of the sheet's last settle batch. */
    @GetMapping("/claims/bulk-settle/batch")
    public BatchView batch(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return new BatchView(service.lastBatch(sheet));
    }

    /** Settles each selected claim that can be settled (a PENDING one counts as settled); reports how many were settled and refused. */
    @ViewerPasses
    @PostMapping("/claims/bulk-settle")
    public BulkSettleService.Result settle(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid BulkSettleRequest request) {
        return service.settle(sheet, request.user(), request.ids());
    }
}
