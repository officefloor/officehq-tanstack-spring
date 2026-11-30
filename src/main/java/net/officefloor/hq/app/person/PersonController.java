package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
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

    /** A person as entered on the form: a name (not blank) and a grade, one of A, B or C. */
    public record PersonRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[ABC]") String grade) {
    }

    /** An editor's save: the person as entered, and the version of the person the editor loaded. */
    public record PersonUpdateRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[ABC]") String grade,
            @NotNull Long version) {
    }

    public record PersonView(Long id, String name, String grade, long version) {
        static PersonView of(Person person) {
            return new PersonView(person.getId(), person.getName(), person.getGrade(), person.getVersion());
        }
    }

    private final PersonService service;

    public PersonController(PersonService service) {
        this.service = service;
    }

    @GetMapping
    public List<PersonView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim()).stream().map(PersonView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable String sheetId, @Valid @RequestBody PersonRequest request) {
        return PersonView.of(service.add(sheetId.trim(), request.user(), request.name(), request.grade()));
    }

    @PutMapping("/{id}")
    public PersonView update(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody PersonUpdateRequest request) {
        return PersonView.of(service.update(sheetId.trim(), request.user(), id, request.version(),
                request.name(), request.grade()));
    }

    /** Two saves of the same person raced, and this one lost: as if it had seen the newer version. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    @ResponseStatus(HttpStatus.PRECONDITION_FAILED)
    public void changedMeanwhile() {
    }
}
