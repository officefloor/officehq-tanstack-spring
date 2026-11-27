package net.officefloor.hq.app.person;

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
@RequestMapping("/api/sheets/{sheet}/import-people")
@Validated
public class PersonImportController {

    /** The import box: lines of name,grade,terms,contact, and who imports them. */
    public record ImportForm(@NotNull @Size(max = 1_000_000) String text, @NotBlank @Size(max = 100) String by) {
    }

    /** What an import did: how many people it added. */
    public record ImportResult(int added) {
    }

    private final PersonImportService service;

    public PersonImportController(PersonImportService service) {
        this.service = service;
    }

    @PostMapping
    public ImportResult importPeople(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody ImportForm body) {
        return new ImportResult(service.importPeople(sheet.trim(), body.text(), body.by().trim()));
    }
}
