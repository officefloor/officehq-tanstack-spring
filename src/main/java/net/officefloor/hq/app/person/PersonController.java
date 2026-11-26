package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    /**
     * A person's fields as the form sends them. The name is stored without surrounding spaces; a blank one is
     * refused. On an edit, {@code version} is the version of the person the editor loaded: a save made after
     * someone else saved the person is refused.
     */
    public record PersonRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[ABC]") String grade,
            @NotBlank @Size(max = 200) String user,
            Long version) {
    }

    public record PersonView(long id, String name, String grade, long version) {
        static PersonView of(Person p) {
            return new PersonView(p.getId(), p.getName(), p.getGrade(), p.getVersion());
        }
    }

    private final PersonService service;

    public PersonController(PersonService service) {
        this.service = service;
    }

    /** The sheet's people, in the order they were added. */
    @GetMapping
    public List<PersonView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(PersonView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable String sheetId, @Valid @RequestBody PersonRequest request) {
        return PersonView.of(service.add(sheetId, request.name(), request.grade(), request.user()));
    }

    @PutMapping("/{id}")
    public PersonView update(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody PersonRequest request) {
        return PersonView.of(service.update(sheetId, id, request.name(), request.grade(), request.user(),
                request.version()));
    }

    /** Someone else saved the person after the editor loaded it (also raised by a race at commit). */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    @ResponseStatus(HttpStatus.PRECONDITION_FAILED)
    public void stale() {
    }
}
