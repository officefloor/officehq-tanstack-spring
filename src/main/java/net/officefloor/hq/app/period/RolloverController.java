package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/periods")
public class RolloverController {

    /** The fiscal year to roll over, by the calendar year it starts in. */
    public record RolloverRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Min(1) @Max(9998) Integer year) {
    }

    /** How many periods the rollover made. */
    public record RolloverView(int made) {
    }

    private final RolloverService service;

    public RolloverController(RolloverService service) {
        this.service = service;
    }

    /** Roll fiscal year FY{@code year} over; refused unless a steward (403) and the year has periods (409). */
    @PostMapping("/rollover")
    public RolloverView rollover(@PathVariable String sheetId, @Valid @RequestBody RolloverRequest request) {
        return new RolloverView(service.rollover(sheetId.trim(), request.user().trim(), request.year()));
    }

    /** Who undoes the last rollover. */
    public record RolloverUndoRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** Undo the sheet's last rollover; refused unless its steward (403) on its day with its periods unclaimed (409). */
    @PostMapping("/rollover/undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undo(@PathVariable String sheetId, @Valid @RequestBody RolloverUndoRequest request) {
        service.undo(sheetId.trim(), request.user().trim());
    }
}
