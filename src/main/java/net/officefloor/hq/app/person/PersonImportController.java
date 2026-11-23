package net.officefloor.hq.app.person;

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
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonImportController {

    /** Pasted lines of name,grade,terms,contact. */
    public record ImportRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 1_000_000) String text) {
    }

    /** How many people were added and how many updated. */
    public record ImportResult(int added, int updated) {
    }

    private final PersonImportService service;

    public PersonImportController(PersonImportService service) {
        this.service = service;
    }

    /** Add or update a person per pasted line, all or none. */
    @PostMapping("/import")
    public ImportResult importPeople(@PathVariable String sheetId, @Valid @RequestBody ImportRequest request) {
        PersonImportService.Outcome out = service.importPeople(sheetId.trim(), request.user().trim(), request.text());
        return new ImportResult(out.added(), out.updated());
    }

    /** A concurrent add that hit the unique-name index is refused like any other duplicate. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
