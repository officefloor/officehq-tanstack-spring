package net.officefloor.hq.app.people;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The people on a sheet: listed in the order they were added, added and edited through one form. */
@RestController
@RequestMapping("/api/sheets/{sheet}/people")
public class PersonController {

    public record PersonView(long id, String name, Grade grade) {
        static PersonView of(Person p) { return new PersonView(p.getId(), p.getName(), p.getGrade()); }
    }

    public record PersonForm(@NotBlank @Size(max = 200) String name, @NotNull Grade grade) {}

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final PersonService service;

    public PersonController(PersonService service) {
        this.service = service;
    }

    @GetMapping
    public List<PersonView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.list(sheet).stream().map(PersonView::of).toList();
    }

    @PostMapping
    public PersonView add(@PathVariable @Pattern(regexp = ID) String sheet,
                          @Valid @RequestBody PersonForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return PersonView.of(service.add(sheet, user, body.name(), body.grade()));
    }

    @PutMapping("/{id}")
    public PersonView update(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                             @Valid @RequestBody PersonForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return PersonView.of(service.update(sheet, user, id, body.name(), body.grade()));
    }

    /** A save that raced another to the same name is caught by the store's unique key: refused as in use. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> nameInUse(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}
