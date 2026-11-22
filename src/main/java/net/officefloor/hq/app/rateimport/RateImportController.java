package net.officefloor.hq.app.rateimport;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
public class RateImportController {

    /** Who imports, and the lines of grade,rate,from,to. */
    public record RateImportRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Size(max = 1_000_000) String text) {
    }

    private final RateImportService service;

    public RateImportController(RateImportService service) {
        this.service = service;
    }

    /** Sets a rate per imported line, or none when any line is refused. */
    @PostMapping("/rates/import")
    public RateImportService.Result importRates(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid RateImportRequest request) {
        return service.importRates(sheet, request.user(), request.text());
    }
}
