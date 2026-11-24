package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.person.PersonService.Statements;
import net.officefloor.hq.app.statement.Statement;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The people kept on a sheet: listing, adding and editing them. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    /** A person as the screen shows them, with how many statements were taken for them and the last
     *  one's due-total (null when none, or n/a) and date (null when none). */
    public record PersonView(long id, String name, String grade, long version, int statementCount,
            String statedTotal, LocalDate statementDate, boolean retired, LocalDate retiredFrom,
            boolean held, List<Long> patronIds) {
        static PersonView of(Person p, Statements s, List<Long> patronIds) {
            Statement last = s.last();
            return new PersonView(p.getId(), p.getName(), p.getGrade(), p.getVersion(), s.count(),
                    last == null || last.getDueTotal() == null ? null : last.getDueTotal().setScale(2).toPlainString(),
                    last == null ? null : last.getTakenOn(), p.isRetired(), p.getRetiredFrom(),
                    p.isHeld(), patronIds);
        }

        static PersonView of(Person p) {
            return of(p, Statements.NONE, List.of());
        }
    }

    /** A name is required (blank is refused); the grade is one of A, B or C. */
    public record PersonRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[ABC]") String grade,
            Long version) {}

    /** The person to name as a patron. */
    public record PatronRequest(@NotNull Long patronId) {}

    /** The date to retire from; blank takes the sheet's today. */
    public record RetireRequest(LocalDate date) {}

    private final PersonService service;

    public PersonController(PersonService service) {
        this.service = service;
    }

    @GetMapping
    public List<PersonView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        String by = user.trim();
        Map<Long, Statements> statements = service.statements(sheetId, by);
        Map<Long, List<Long>> patrons = service.patrons(sheetId, by);
        return service.list(sheetId, by).stream()
                .map(p -> PersonView.of(p, statements.getOrDefault(p.getId(), Statements.NONE),
                        patrons.getOrDefault(p.getId(), List.of())))
                .toList();
    }

    @PostMapping
    public PersonView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PersonRequest body) {
        return PersonView.of(service.add(sheetId, user.trim(), body.name(), body.grade()));
    }

    @PutMapping("/{id}")
    public PersonView update(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PersonRequest body) {
        Person saved = service.update(sheetId, user.trim(), id, body.name(), body.grade(), body.version());
        return view(sheetId, user.trim(), saved);
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody(required = false) RetireRequest body) {
        Person saved = service.retire(sheetId, user.trim(), id, body == null ? null : body.date());
        return view(sheetId, user.trim(), saved);
    }

    @PostMapping("/{id}/hold")
    public PersonView hold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        Person saved = service.toggleHold(sheetId, user.trim(), id);
        return view(sheetId, user.trim(), saved);
    }

    @PostMapping("/{id}/patrons")
    public PersonView addPatron(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PatronRequest body) {
        Person saved = service.addPatron(sheetId, user.trim(), id, body.patronId());
        return view(sheetId, user.trim(), saved);
    }

    private PersonView view(String sheetId, String by, Person p) {
        return PersonView.of(p, service.statements(sheetId, by).getOrDefault(p.getId(), Statements.NONE),
                service.patrons(sheetId, by).getOrDefault(p.getId(), List.of()));
    }
}
