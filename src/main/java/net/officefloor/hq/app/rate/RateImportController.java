package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/rates/import")
public class RateImportController {

    /** A rate import, made by the signed-in user: lines of grade,rate,from,to. */
    public record ImportRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200_000) String text) {
    }

    /** How many rates the import set. */
    public record ImportResult(int set) {
    }

    private final RateImportService service;

    public RateImportController(RateImportService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ImportResult importRates(@PathVariable String sheetId, @Valid @RequestBody ImportRequest request) {
        return new ImportResult(service.importRates(sheetId.trim(), request.user(), request.text()));
    }
}
