package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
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

    /**
     * An edit: the new values and the version of the person the editor loaded. The grade is recorded
     * from {@code gradeFrom} (blank: the sheet's today).
     */
    public record PersonEditRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 200) String name, @NotNull Grade grade, @NotNull Long version,
            LocalDate gradeFrom) {
    }

    /** A retirement: who retires the person, and from when (blank: the sheet's today). */
    public record RetireRequest(@NotBlank @Size(max = 100) String user, LocalDate from) {
    }

    /** A hold or release: who presses it. */
    public record HoldRequest(@NotBlank @Size(max = 100) String user) {
    }

    public record PersonView(Long id, String name, Grade grade, long version, LocalDate retiredFrom,
            boolean held) {
        /** The person as listed: with the grade in force on the sheet's today. */
        static PersonView of(Person p, LocalDate today) {
            return new PersonView(p.getId(), p.getName(), p.gradeOn(today), p.getVersion(), p.getRetiredFrom(),
                    p.isHeld());
        }
    }

    private final PersonService service;
    private final RollupService rollup;
    private final SheetService sheets;

    public PersonController(PersonService service, RollupService rollup, SheetService sheets) {
        this.service = service;
        this.rollup = rollup;
        this.sheets = sheets;
    }

    private PersonView view(String sheet, Person p) {
        return PersonView.of(p, sheets.today(sheet));
    }

    /** The sheet's people in the order they were added. */
    @GetMapping
    public List<PersonView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        List<Person> list = service.list(sheet);
        LocalDate today = sheets.today(sheet);
        return list.stream().map(p -> PersonView.of(p, today)).toList();
    }

    /** Adds a person. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid PersonRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.add(sheet, request.user(), request.name(), request.grade())));
    }

    /** Edits a person. */
    @PutMapping("/{id}")
    public PersonView update(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid PersonEditRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.update(sheet, request.user(), id, request.version(), request.name(), request.grade(),
                        request.gradeFrom())));
    }

    /** Retires a person from a date. */
    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid RetireRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.retire(sheet, request.user(), id, request.from())));
    }

    /** Puts a person on hold, or takes them off hold when already held. */
    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid HoldRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.toggleHold(sheet, request.user(), id)));
    }
}
