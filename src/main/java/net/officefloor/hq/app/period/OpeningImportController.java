package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/openings")
public class OpeningImportController {

    /** Pasted lines of name,period,amount. */
    public record ImportRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 1_000_000) String text) {
    }

    /** How many lines went through. */
    public record ImportResult(int imported) {
    }

    private final OpeningImportService service;

    public OpeningImportController(OpeningImportService service) {
        this.service = service;
    }

    /** Add each pasted line's amount to the person's opening balance for the period, all or none. */
    @PostMapping("/import")
    public ImportResult importOpenings(@PathVariable String sheetId, @Valid @RequestBody ImportRequest request) {
        return new ImportResult(service.importOpenings(sheetId.trim(), request.user().trim(), request.text()));
    }
}
