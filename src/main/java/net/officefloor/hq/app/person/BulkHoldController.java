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
public class BulkHoldController {

    /** The selected people, by id, the date the hold starts (null: the sheet's today) and an
     *  optional to-date (null: no end). */
    public record BulkHoldRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids,
            LocalDate from, LocalDate to) {
    }

    private final BulkHoldService service;

    public BulkHoldController(BulkHoldService service) {
        this.service = service;
    }

    /** Hold every selected person, in list order; answers how many were held. */
    @PostMapping("/bulk-hold")
    public BulkHoldService.Result hold(@PathVariable String sheetId, @Valid @RequestBody BulkHoldRequest request) {
        return service.hold(sheetId.trim(), request.user().trim(), request.ids(), request.from(), request.to());
    }
}
