package net.officefloor.hq.app.importing;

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
public class PeopleImportController {

    /** Who imports, and the lines of name,grade,terms,contact. */
    public record ImportRequest(@NotBlank @Size(max = 100) String user, @NotNull @Size(max = 1_000_000) String text) {
    }

    /** How many people were added. */
    public record ImportResult(int added) {
    }

    private final PeopleImportService service;

    public PeopleImportController(PeopleImportService service) {
        this.service = service;
    }

    /** Adds a person per imported line, or none when any line is refused. */
    @PostMapping("/people/import")
    public ImportResult importPeople(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid ImportRequest request) {
        return new ImportResult(service.importPeople(sheet, request.user(), request.text()));
    }
}
