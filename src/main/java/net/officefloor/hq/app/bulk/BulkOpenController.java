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
public class BulkOpenController {

    /** Who opens the claims, and the ids of the claims selected. */
    public record BulkOpenRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids) {
    }

    private final BulkOpenService service;

    public BulkOpenController(BulkOpenService service) {
        this.service = service;
    }

    /** Opens each selected claim that can be opened; reports how many were opened and refused. */
    @ViewerPasses
    @PostMapping("/claims/bulk-open")
    public BulkOpenService.Result open(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid BulkOpenRequest request) {
        return service.open(sheet, request.user(), request.ids());
    }
}
