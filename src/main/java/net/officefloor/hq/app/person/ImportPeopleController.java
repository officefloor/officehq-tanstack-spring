package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The import box: lines of name,grade,terms,contact become people (see {@link ImportPeopleService}). */
@RestController
@RequestMapping("/api/sheets/{sheetId}/people/import")
public class ImportPeopleController {

    /** The pasted text, one person per line. */
    public record ImportForm(@NotNull @Size(max = 200_000) String text, @NotBlank @Size(max = 100) String user) {}

    /** How many people the import added, and how many it updated. */
    public record Result(int added, int updated) {}

    private final ImportPeopleService service;
    private final RoleService roles;

    public ImportPeopleController(ImportPeopleService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result importPeople(@PathVariable String sheetId, @Valid @RequestBody ImportForm form) {
        roles.requireEditor(sheetId, form.user());
        ImportPeopleService.Outcome outcome = service.importPeople(sheetId, form.user(), form.text());
        return new Result(outcome.added(), outcome.updated());
    }
}
