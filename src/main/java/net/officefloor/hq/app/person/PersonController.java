package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheet}/people")
@Validated
public class PersonController {

    public record PersonView(Long id, String name, String grade, long version) {
        static PersonView of(Person p) {
            return new PersonView(p.getId(), p.getName(), p.getGrade(), p.getVersion());
        }
    }

    /**
     * The person form: a name (required) and a grade, one of A, B or C. An edit also carries the
     * version of the person its editor loaded (required for an edit, ignored on an add).
     */
    public record PersonForm(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[ABC]") String grade,
            @NotBlank @Size(max = 100) String by,
            Long version) {
    }

    private final PersonService service;

    public PersonController(PersonService service) {
        this.service = service;
    }

    @GetMapping
    public List<PersonView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(PersonView::of).toList();
    }

    @PostMapping
    public PersonView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody PersonForm body) {
        return PersonView.of(service.add(sheet.trim(), body.name().trim(), body.grade(), body.by().trim()));
    }

    @PutMapping("/{id}")
    public PersonView edit(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody PersonForm body) {
        if (body.version() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "version is required");
        }
        return PersonView.of(service.edit(sheet.trim(), id, body.version(), body.name().trim(), body.grade(),
                body.by().trim()));
    }
}
