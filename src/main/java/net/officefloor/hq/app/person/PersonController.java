package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The people on a sheet. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
@Validated
public class PersonController {

    /** A person as the screen shows it: grade is the one in force on the sheet's today, grades all
     *  the dated ones; retiredFrom is null when the person is not retired. */
    public record PersonView(long id, String name, String grade, List<GradeView> grades, long version,
            boolean retired, LocalDate retiredFrom, boolean held) {
        /** The person as shown on the sheet's today: with the grade in force then. */
        static PersonView of(Person p, LocalDate today) {
            return new PersonView(p.getId(), p.getName(), p.gradeOn(today),
                    p.getGrades().stream().map(g -> new GradeView(g.getFrom(), g.getGrade())).toList(), p.getVersion(), p.isRetired(),
                    p.getRetiredFrom(), p.isHeld());
        }
    }

    /** One of a person's grades: in force from its from-date (null: from the beginning of time). */
    public record GradeView(LocalDate from, String grade) {
    }

    /** A person as the form submits it: a name (required) and a grade, A, B or C. */
    public record PersonRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[ABC]") String grade) {
    }

    /** An edit of a person: its new values, the date its grade applies from (blank for the sheet's
     *  today) and the version of the person the editor loaded. */
    public record PersonEditRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[ABC]") String grade,
            LocalDate gradeFrom,
            @NotNull Long version) {
    }

    /** A retirement: the date the person is retired from (blank for the sheet's today). */
    public record RetireRequest(LocalDate from) {
    }

    private final PersonService service;

    public PersonController(PersonService service) {
        this.service = service;
    }

    @GetMapping
    public List<PersonView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        List<Person> people = service.list(sheetId, userOf(user));
        LocalDate today = service.today(sheetId, userOf(user));
        return people.stream().map(p -> PersonView.of(p, today)).toList();
    }

    @PostMapping
    public PersonView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid PersonRequest request) {
        return view(sheetId, user, service.add(sheetId, userOf(user), request.name(), request.grade()));
    }

    @PutMapping("/{id}")
    public PersonView update(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid PersonEditRequest request) {
        return view(sheetId, user, service.update(sheetId, userOf(user), id, request.version(), request.name(),
                request.grade(), request.gradeFrom()));
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody RetireRequest request) {
        return view(sheetId, user, service.retire(sheetId, userOf(user), id, request.from()));
    }

    /** Put the person on hold; refused (409) when they are already held. */
    @PostMapping("/{id}/hold")
    public PersonView hold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(sheetId, user, service.hold(sheetId, userOf(user), id, true));
    }

    /** Take the person off hold; refused (409) when they are not held. */
    @PostMapping("/{id}/release")
    public PersonView release(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(sheetId, user, service.hold(sheetId, userOf(user), id, false));
    }

    private PersonView view(String sheetId, String user, Person person) {
        return PersonView.of(person, service.today(sheetId, userOf(user)));
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
