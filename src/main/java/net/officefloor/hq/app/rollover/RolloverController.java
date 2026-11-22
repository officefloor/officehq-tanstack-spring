package net.officefloor.hq.app.rollover;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class RolloverController {

    /** Who rolls over, and the fiscal year to roll over (FY<year>). */
    public record RolloverRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\s*\\d{4}\\s*") String year) {
    }

    /** How many periods the rollover made. */
    public record Result(int made) {
    }

    /** Who undoes the last rollover. */
    public record UndoRequest(@NotBlank @Size(max = 100) String user) {
    }

    private final RolloverService service;

    public RolloverController(RolloverService service) {
        this.service = service;
    }

    /** Rolls the fiscal year over into the next one. */
    @PostMapping("/rollover")
    public Result rollover(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid RolloverRequest request) {
        return new Result(service.rollover(sheet, request.user(), Integer.parseInt(request.year().strip())));
    }

    /** Undoes the sheet's last rollover. */
    @PostMapping("/rollover/undo")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void undo(@PathVariable @NotBlank @Size(max = 100) String sheet, @RequestBody @Valid UndoRequest request) {
        service.undo(sheet, request.user());
    }
}
