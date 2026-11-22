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
public class BulkRetireController {

    /** Who retires the people, from when (blank: the sheet's today), and the ids selected. */
    public record BulkRetireRequest(@NotBlank @Size(max = 100) String user, LocalDate from,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids) {
    }

    private final BulkRetireService service;

    public BulkRetireController(BulkRetireService service) {
        this.service = service;
    }

    /** Retires each selected person from the date; reports how many were retired. */
    @ViewerPasses
    @PostMapping("/people/bulk-retire")
    public BulkRetireService.Result retire(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid BulkRetireRequest request) {
        return service.retire(sheet, request.user(), request.from(), request.ids());
    }
}
