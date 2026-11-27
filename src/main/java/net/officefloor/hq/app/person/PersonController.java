package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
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

    public record PersonView(Long id, String name, String grade, long version, boolean retired,
            LocalDate retiredFrom, boolean held, List<Long> patronIds) {
        static PersonView of(Person p, List<Long> patronIds) {
            return new PersonView(p.getId(), p.getName(), p.getGrade(), p.getVersion(), p.isRetired(),
                    p.getRetiredFrom(), p.isHeld(), patronIds);
        }
    }

    /** The patron form: the id of the person named as patron, and who is acting. */
    public record PatronForm(@NotNull Long patronId, @NotBlank @Size(max = 100) String by) {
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

    /** The retire form: the date the person is retired from (blank takes the sheet's today). */
    public record RetireForm(@Size(max = 20) String from, @NotBlank @Size(max = 100) String by) {

        LocalDate fromValue() {
            if (from == null || from.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(from.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from must be yyyy-mm-dd");
            }
        }
    }

    /** The hold / release form: who is acting. */
    public record ByForm(@NotBlank @Size(max = 100) String by) {
    }

    private final PersonService service;

    public PersonController(PersonService service) {
        this.service = service;
    }

    @GetMapping
    public List<PersonView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        String id = sheet.trim();
        List<Person> all = service.list(id);
        Map<Long, List<Long>> patrons = service.patronIds(all);
        return all.stream().map(p -> PersonView.of(p, patrons.getOrDefault(p.getId(), List.of()))).toList();
    }

    @PostMapping
    public PersonView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody PersonForm body) {
        return view(service.add(sheet.trim(), body.name().trim(), body.grade(), body.by().trim()));
    }

    @PutMapping("/{id}")
    public PersonView edit(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody PersonForm body) {
        if (body.version() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "version is required");
        }
        return view(service.edit(sheet.trim(), id, body.version(), body.name().trim(), body.grade(),
                body.by().trim()));
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody RetireForm body) {
        return view(service.retire(sheet.trim(), id, body.fromValue(), body.by().trim()));
    }

    @PostMapping("/{id}/patrons")
    public PersonView addPatron(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody PatronForm body) {
        return view(service.addPatron(sheet.trim(), id, body.patronId(), body.by().trim()));
    }

    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(service.setHeld(sheet.trim(), id, true, body.by().trim()));
    }

    @PostMapping("/{id}/release")
    public PersonView release(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(service.setHeld(sheet.trim(), id, false, body.by().trim()));
    }

    private PersonView view(Person p) {
        return PersonView.of(p, service.patronIds(List.of(p)).getOrDefault(p.getId(), List.of()));
    }
}
