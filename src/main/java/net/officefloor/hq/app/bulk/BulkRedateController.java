package net.officefloor.hq.app.bulk;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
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
public class BulkRedateController {

    /** Who re-dates the claims, the ids of the claims selected, and the new date (blank: the sheet's today). */
    public record BulkRedateRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids, LocalDate date) {
    }

    private final BulkRedateService service;

    public BulkRedateController(BulkRedateService service) {
        this.service = service;
    }

    /** Re-dates each selected claim that can be re-dated; reports how many were re-dated and refused. */
    @ViewerPasses
    @PostMapping("/claims/bulk-redate")
    public BulkRedateService.Result redate(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid BulkRedateRequest request) {
        return service.redate(sheet, request.user(), request.ids(), request.date());
    }
}
