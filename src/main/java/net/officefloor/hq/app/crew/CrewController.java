package net.officefloor.hq.app.crew;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's crews: listing them, adding one, and adding a member to one. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}/crews")
public class CrewController {

    public record PersonRef(long id, String name) {}

    /** A crew with its lead (null when it has none) and its members (in the order added). */
    public record CrewView(long id, String name, PersonRef lead, List<PersonRef> members) {
        static CrewView of(CrewService.CrewLine c) {
            return new CrewView(c.crew().getId(), c.crew().getName(),
                    c.lead() == null ? null : new PersonRef(c.lead().getId(), c.lead().getName()),
                    c.members().stream().map(p -> new PersonRef(p.getId(), p.getName())).toList());
        }
    }

    public record AddedCrew(long id, String name) {}

    public record AddedMember(long id, long personId) {}

    /** The name (required, one line) and the lead (a person of the sheet). */
    public record CrewRequest(@NotBlank @Size(max = 200) @Pattern(regexp = "[^\\r\\n]*") String name,
                              @NotNull Long leadId) {}

    public record MemberRequest(@NotNull Long personId) {}

    private final CrewService service;

    public CrewController(CrewService service) {
        this.service = service;
    }

    @GetMapping
    public List<CrewView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.list(sheetId, user.trim()).stream().map(CrewView::of).toList();
    }

    @PostMapping
    public AddedCrew add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid CrewRequest body) {
        Crew c = service.add(sheetId, user.trim(), body.name(), body.leadId());
        return new AddedCrew(c.getId(), c.getName());
    }

    @PostMapping("/{crewId}/members")
    public AddedMember addMember(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long crewId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid MemberRequest body) {
        CrewMember m = service.addMember(sheetId, user.trim(), crewId, body.personId());
        return new AddedMember(m.getId(), m.getPersonId());
    }
}
