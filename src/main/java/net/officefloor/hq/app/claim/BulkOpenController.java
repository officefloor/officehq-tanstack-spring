package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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

    private final BulkOpenService service;

    public BulkOpenController(BulkOpenService service) {
        this.service = service;
    }

    /** Open every selected claim that can be opened; answers how many were opened and refused. */
    @PostMapping("/claims/bulk-open")
    public BulkOpenService.Result open(@PathVariable String sheetId, @Valid @RequestBody BulkOpenRequest request) {
        return service.open(sheetId.trim(), request.user().trim(), request.ids());
    }

    /** Settle every selected claim that can be settled; answers how many were settled and refused. */
    @PostMapping("/claims/bulk-settle")
    public BulkOpenService.SettleResult settle(@PathVariable String sheetId,
            @Valid @RequestBody BulkOpenRequest request) {
        return service.settle(sheetId.trim(), request.user().trim(), request.ids());
    }
}
