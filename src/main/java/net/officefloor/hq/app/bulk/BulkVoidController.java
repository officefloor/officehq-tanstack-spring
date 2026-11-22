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
public class BulkVoidController {

    /** Who voids the claims, the ids of the claims selected, and the reason from the sheet's list (blank or null for none). */
    public record BulkVoidRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids, @Size(max = 100) String reason) {
    }

    private final BulkVoidService service;

    public BulkVoidController(BulkVoidService service) {
        this.service = service;
    }

    /** Voids each selected claim that can be voided; reports how many were voided and refused. */
    @ViewerPasses
    @PostMapping("/claims/bulk-void")
    public BulkVoidService.Result voidClaims(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid BulkVoidRequest request) {
        return service.voidClaims(sheet, request.user(), request.ids(), request.reason());
    }
}
