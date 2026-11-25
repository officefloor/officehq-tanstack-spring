package net.officefloor.hq.app.person;

import jakarta.persistence.OptimisticLockException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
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

/** The people on a sheet: list them (in the order added), add one, edit one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    /**
     * A person's fields as the form submits them. A blank name is refused (400); a name already in
     * use on the sheet, ignoring case and surrounding spaces, is refused (409). An edit carries the
     * version the editor loaded; when someone else has saved the person since, it is refused (412).
     */
    public record PersonForm(
            @NotBlank @Size(max = 100) String name,
            @NotNull @Pattern(regexp = "[ABC]") String grade,
            @NotBlank @Size(max = 100) String user,
            Long version) {}

    /** Retire a person from a date; a missing date takes the sheet's today. */
    public record RetireForm(LocalDate date, @NotBlank @Size(max = 100) String user) {}

    /** A person as shown; {@code version} is what an editor sends back when it saves. */
    public record PersonView(Long id, String name, String grade, long version, boolean retired, LocalDate retiredFrom,
                             boolean held) {
        static PersonView of(Person p) {
            return new PersonView(p.getId(), p.getName(), p.getGrade(), p.getVersion(), p.isRetired(),
                    p.getRetiredFrom(), p.isHeld());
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
        return PersonView.of(service.edit(sheetId, form.user(), id, form.version(), form.name(), form.grade()));
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable String sheetId, @PathVariable Long id,
                             @Valid @RequestBody RetireForm form) {
        return PersonView.of(service.retire(sheetId, form.user(), id, form.date()));
    }

    /** Who puts a person on hold, or takes them off it. */
    public record HoldForm(@NotBlank @Size(max = 100) String user) {}

    /** Puts the person on hold, or takes them off hold when they are held. */
    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody HoldForm form) {
        return PersonView.of(service.toggleHold(sheetId, form.user(), id));
    }

    /** A save that lost a race for a name to another user is refused like any duplicate name. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void nameTaken() {}

    /** A save that lost a race with another user's save of the same person (see {@link Person#getVersion()}). */
    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    @ResponseStatus(HttpStatus.PRECONDITION_FAILED)
    public void stale() {}
}
