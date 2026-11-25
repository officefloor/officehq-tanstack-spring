package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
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

/** The people on a sheet: list them (in the order added), add one, edit one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    /**
     * A person's fields as the form submits them. A blank name is refused (400); a name already in
     * use on the sheet, ignoring case and surrounding spaces, is refused (409).
     */
    public record PersonForm(
            @NotBlank @Size(max = 100) String name,
            @NotNull @Pattern(regexp = "[ABC]") String grade,
            @NotBlank @Size(max = 100) String user) {}

    public record PersonView(Long id, String name, String grade) {
        static PersonView of(Person p) {
            return new PersonView(p.getId(), p.getName(), p.getGrade());
        }
    }

    private final PersonService service;

    public PersonController(PersonService service) {
        this.service = service;
    }

    @GetMapping
    public List<PersonView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(PersonView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable String sheetId, @Valid @RequestBody PersonForm form) {
        return PersonView.of(service.add(sheetId, form.user(), form.name(), form.grade()));
    }

    @PutMapping("/{id}")
    public PersonView edit(@PathVariable String sheetId, @PathVariable Long id,
                           @Valid @RequestBody PersonForm form) {
        return PersonView.of(service.edit(sheetId, form.user(), id, form.name(), form.grade()));
    }

    /** A save that lost a race for a name to another user is refused like any duplicate name. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void nameTaken() {}
}
