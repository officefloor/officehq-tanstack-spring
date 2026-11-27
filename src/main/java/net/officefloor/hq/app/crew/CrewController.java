package net.officefloor.hq.app.crew;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.person.Person;
import org.springframework.http.HttpStatus;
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

    public record CrewRequest(@NotNull @Size(max = 200) String name, @NotNull Long leadId,
            @NotBlank @Size(max = 200) String user) {
    }

    public record MemberRequest(@NotNull Long personId, @NotBlank @Size(max = 200) String user) {
    }

    /** A member as the screen shows it. */
    public record MemberView(long id, long personId, String name) {
        static MemberView of(CrewMember m) {
            return new MemberView(m.getId(), m.getPerson().getId(), m.getPerson().getName());
        }
    }

    /** A crew as the screen shows it: its lead, members and due-total (two decimals, n/a skipped). */
    public record CrewView(long id, String name, Long leadId, String lead, List<MemberView> members,
            String dueTotal) {
        static CrewView of(Crew c, Map<Long, String> dues) {
            Person lead = c.getLead();
            return new CrewView(c.getId(), c.getName(), lead == null ? null : lead.getId(),
                    lead == null ? "" : lead.getName(),
                    c.getMembers().stream().map(MemberView::of).toList(), CrewService.dueTotal(c, dues));
        }
    }

    private final CrewService service;
    private final AccessService access;

    public CrewController(CrewService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** The sheet's crews, by name. */
    @GetMapping
    public List<CrewView> list(@PathVariable String sheetId) {
        List<Crew> crews = service.list(sheetId);
        Map<Long, String> dues = service.dueTotals(sheetId);
        return crews.stream().map(c -> CrewView.of(c, dues)).toList();
    }

    /** Add a crew with its lead to the sheet. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CrewView add(@PathVariable String sheetId, @Valid @RequestBody CrewRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.add(sheetId, request.name(), request.leadId(), request.user()).getId());
    }

    /** Add a member to the named crew. */
    @PostMapping("/{crew}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public CrewView addMember(@PathVariable String sheetId, @PathVariable String crew,
            @Valid @RequestBody MemberRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.addMember(sheetId, crew, request.personId(), request.user()).getId());
    }

    private CrewView view(String sheetId, long crewId) {
        return list(sheetId).stream().filter(v -> v.id() == crewId).findFirst().orElseThrow();
    }
}
