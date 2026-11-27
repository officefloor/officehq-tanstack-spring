package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheetId}/rollover")
public class RolloverController {

    /** The fiscal year to roll over (the calendar year its first day falls in), and who rolls it. */
    public record RolloverRequest(@NotBlank @Pattern(regexp = "\\s*\\d{4}\\s*") String year,
            @NotBlank @Size(max = 200) String user) {
    }

    /** How many periods the rollover made for the next year. */
    public record RolloverResult(int made) {
    }

    /** Who undoes the sheet's last rollover. */
    public record UndoRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** The old fiscal year whose rollover was undone. */
    public record UndoResult(String fy) {
    }

    private final RolloverService service;
    private final AccessService access;

    public RolloverController(RolloverService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    @PostMapping
    public RolloverResult rollover(@PathVariable String sheetId, @Valid @RequestBody RolloverRequest request) {
        access.requireEditor(sheetId, request.user());
        int year = Integer.parseInt(request.year().strip());
        if (year < 1 || year >= 9999) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a year");
        }
        return new RolloverResult(service.rollover(sheetId, year, request.user()));
    }

    @PostMapping("/undo")
    public UndoResult undo(@PathVariable String sheetId, @Valid @RequestBody UndoRequest request) {
        access.requireEditor(sheetId, request.user());
        return new UndoResult(service.undo(sheetId, request.user()));
    }
}
