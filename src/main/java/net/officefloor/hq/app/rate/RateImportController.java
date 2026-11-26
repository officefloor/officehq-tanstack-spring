package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/import-rates")
public class RateImportController {

    /** The pasted lines of {@code grade,rate,from,to}, and who imports them. */
    public record ImportRequest(@NotNull @Size(max = 1_000_000) String text, @NotBlank @Size(max = 200) String user) {
    }

    /** How many rates the import set. */
    public record ImportView(int set) {
    }

    private final RateImportService service;
    private final AccessService access;

    public RateImportController(RateImportService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    @PostMapping
    public ImportView importRates(@PathVariable String sheetId, @Valid @RequestBody ImportRequest request) {
        access.requireEditor(sheetId, request.user());
        return new ImportView(service.importRates(sheetId, request.text(), request.user()));
    }
}
