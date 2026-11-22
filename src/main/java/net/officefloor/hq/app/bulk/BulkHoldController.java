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
public class BulkHoldController {

    /** Who holds the people, from when (blank: the sheet's today), to when (blank: open-ended), and the ids selected. */
    public record BulkHoldRequest(@NotBlank @Size(max = 100) String user, LocalDate from, LocalDate to,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids) {
    }

    private final BulkHoldService service;

    public BulkHoldController(BulkHoldService service) {
        this.service = service;
    }

    /** Holds each selected person over the dates; reports how many were held. */
    @ViewerPasses
    @PostMapping("/people/bulk-hold")
    public BulkHoldService.Result hold(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid BulkHoldRequest request) {
        return service.hold(sheet, request.user(), request.from(), request.to(), request.ids());
    }
}
