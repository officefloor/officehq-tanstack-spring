package net.officefloor.hq.app.person;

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
@RequestMapping("/api/sheets/{sheetId}/people")
public class BulkRetireController {

    /** The selected people, by id, and the date they are retired from (null: the sheet's today). */
    public record BulkRetireRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids,
            LocalDate from) {
    }

    private final BulkRetireService service;

    public BulkRetireController(BulkRetireService service) {
        this.service = service;
    }

    /** Retire every selected person from the date, in list order; answers how many were retired. */
    @PostMapping("/bulk-retire")
    public BulkRetireService.Result retire(@PathVariable String sheetId, @Valid @RequestBody BulkRetireRequest request) {
        return service.retire(sheetId.trim(), request.user().trim(), request.ids(), request.from());
    }
}
