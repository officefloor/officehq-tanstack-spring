package net.officefloor.hq.app.peopleimport;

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
@RequestMapping("/api/sheets/{sheetId}/import-people")
public class PeopleImportController {

    /** The pasted lines of {@code name,grade,terms,contact}, and who imports them. */
    public record ImportRequest(@NotNull @Size(max = 1_000_000) String text, @NotBlank @Size(max = 200) String user) {
    }

    /** How many people the import added, and how many it updated. */
    public record ImportView(int added, int updated) {
    }

    private final PeopleImportService service;
    private final AccessService access;

    public PeopleImportController(PeopleImportService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    @PostMapping
    public ImportView importPeople(@PathVariable String sheetId, @Valid @RequestBody ImportRequest request) {
        access.requireEditor(sheetId, request.user());
        PeopleImportService.Result result = service.importPeople(sheetId, request.text(), request.user());
        return new ImportView(result.added(), result.updated());
    }
}
