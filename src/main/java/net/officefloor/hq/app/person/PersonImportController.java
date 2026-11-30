package net.officefloor.hq.app.person;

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
@RequestMapping("/api/sheets/{sheetId}/people/import")
public class PersonImportController {

    /** An import, made by the signed-in user: lines of name,grade,terms,contact. */
    public record ImportRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200_000) String text) {
    }

    /** How many people the import added, and how many it updated. */
    public record ImportResult(int added, int updated) {
    }

    private final PersonImportService service;

    public PersonImportController(PersonImportService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ImportResult importPeople(@PathVariable String sheetId, @Valid @RequestBody ImportRequest request) {
        PersonImportService.Result result = service.importPeople(sheetId.trim(), request.user(), request.text());
        return new ImportResult(result.added(), result.updated());
    }
}
