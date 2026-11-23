package net.officefloor.hq.app.crew;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/crews")
public class CrewController {

    public record CrewRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 200) String name,
            @NotNull Long leadId) {
    }

    public record MemberRequest(@NotBlank @Size(max = 200) String user, @NotNull Long personId) {
    }

    /** A person in a crew as the screen sees it: their id and name. */
    public record PersonView(Long personId, String name) {
    }

    /** A crew as the screen sees it: its name, its lead, and its members in the order they were
     *  added. The screen adds up the due-totals. */
    public record CrewView(String name, PersonView lead, List<PersonView> members) {
    }

    /** What was added: its id. */
    public record Added(long id) {
    }

    private final CrewService service;
    private final PersonRepository people;
    private final AsOf asOf;
    private final HistoryService history;

    public CrewController(CrewService service, PersonRepository people, AsOf asOf, HistoryService history) {
        this.service = service;
        this.people = people;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet's crews, by name. */
    @GetMapping
    @Transactional(readOnly = true)
    public List<CrewView> list(@PathVariable String sheetId) {
        String sheet = sheetId.trim();
        List<Crew> crews = service.list(sheet);
        java.time.LocalDate day = asOf.date().orElse(null);
        List<Person> listed = day != null ? history.listAsOf(sheet, Person.class, day)
                : people.findBySheetIdOrderByPositionAscIdAsc(sheet);
        Map<Long, Person> byId = listed.stream().collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<CrewMember>> byCrew = service.members(crews).stream()
                .collect(Collectors.groupingBy(CrewMember::getCrewId));
        List<CrewView> out = new ArrayList<>();
        for (Crew c : crews) {
            List<PersonView> members = byCrew.getOrDefault(c.getId(), List.of()).stream()
                    .map(m -> view(m.getPersonId(), byId)).toList();
            out.add(new CrewView(c.getName(), view(c.getLeadPersonId(), byId), members));
        }
        return out;
    }

    private static PersonView view(Long personId, Map<Long, Person> byId) {
        Person p = byId.get(personId);
        return new PersonView(personId, p == null ? "" : p.getName());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Added add(@PathVariable String sheetId, @Valid @RequestBody CrewRequest request) {
        return new Added(service.add(sheetId.trim(), request.user().trim(), request.name(), request.leadId()).getId());
    }

    @PostMapping("/{crew}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public Added addMember(@PathVariable String sheetId, @PathVariable String crew,
            @Valid @RequestBody MemberRequest request) {
        return new Added(service.addMember(sheetId.trim(), request.user().trim(), crew, request.personId()).getId());
    }

    /** A concurrent add of the same crew, or the same member, hit a unique index: refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
