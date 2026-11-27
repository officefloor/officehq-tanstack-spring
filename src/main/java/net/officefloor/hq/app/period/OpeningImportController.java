package net.officefloor.hq.app.period;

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
@RequestMapping("/api/sheets/{sheetId}/import-openings")
public class OpeningImportController {

    /** The pasted lines of {@code name,period,amount}, and who pastes them. */
    public record ImportRequest(@NotNull @Size(max = 1_000_000) String text, @NotBlank @Size(max = 200) String user) {
    }

    /** How many lines went through. */
    public record ImportView(int done) {
    }

    private final OpeningImportService service;
    private final AccessService access;

    public OpeningImportController(OpeningImportService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    @PostMapping
    public ImportView importOpenings(@PathVariable String sheetId, @Valid @RequestBody ImportRequest request) {
        access.requireEditor(sheetId, request.user());
        return new ImportView(service.importOpenings(sheetId, request.text(), request.user()));
    }
}
