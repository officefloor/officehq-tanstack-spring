package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateImportController {

    /** Pasted lines of grade,rate,from,to. */
    public record ImportRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 1_000_000) String text) {
    }

    /** How many rates were set. */
    public record ImportResult(int set) {
    }

    private final RateImportService service;

    public RateImportController(RateImportService service) {
        this.service = service;
    }

    /** Set a rate per pasted line, all or none. */
    @PostMapping("/import")
    public ImportResult importRates(@PathVariable String sheetId, @Valid @RequestBody ImportRequest request) {
        return new ImportResult(service.importRates(sheetId.trim(), request.user().trim(), request.text()));
    }

    /** Two users setting a new rate for the same grade and from-date at once: the loser is refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void conflict() {
    }
}
