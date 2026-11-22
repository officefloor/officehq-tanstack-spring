package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/people")
@Validated
public class PersonController {

    public record PersonRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 200) String name, @NotNull Grade grade) {
    }

    /** An edit: the new values and the version of the person the editor loaded. */
    public record PersonEditRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 200) String name, @NotNull Grade grade, @NotNull Long version) {
    }

    public record PersonView(Long id, String name, Grade grade, long version) {
        static PersonView of(Person p) {
            return new PersonView(p.getId(), p.getName(), p.getGrade(), p.getVersion());
        }
    }

    private final PersonService service;
    private final RollupService rollup;

    public PersonController(PersonService service, RollupService rollup) {
        this.service = service;
        this.rollup = rollup;
    }

    /** The sheet's people in the order they were added. */
    @GetMapping
    public List<PersonView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet).stream().map(PersonView::of).toList();
    }

    /** Adds a person. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid PersonRequest request) {
        return PersonView.of(rollup.change(sheet, request.user(),
                () -> service.add(sheet, request.user(), request.name(), request.grade())));
    }

    /** Edits a person. */
    @PutMapping("/{id}")
    public PersonView update(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid PersonEditRequest request) {
        return PersonView.of(rollup.change(sheet, request.user(),
                () -> service.update(sheet, request.user(), id, request.version(), request.name(), request.grade())));
    }
}
