package net.officefloor.hq.app.crew;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/crews")
@Validated
public class CrewController {

    /** A crew member as the screen shows it. */
    public record MemberView(Long personId, String name) {
    }

    /** A crew as the screen shows it: its lead, members and due-total (two decimals). */
    public record CrewView(Long id, String name, Long leadId, String lead, List<MemberView> members, String dueTotal) {
        static CrewView of(CrewService.CrewState s) {
            return new CrewView(s.crew().getId(), s.crew().getName(), s.crew().getLeadId(),
                    s.lead() == null ? "" : s.lead().getName(),
                    s.members().stream().map(p -> new MemberView(p.getId(), p.getName())).toList(),
                    s.dueTotal().toPlainString());
        }
    }

    /** The add-crew form: a name (blank is refused by the service) and the lead's person id. */
    public record CrewForm(@NotNull @Size(max = 200) String name, Long leadId, @NotBlank @Size(max = 100) String by) {
    }

    /** The add-member form: the person to add. */
    public record MemberForm(Long personId, @NotBlank @Size(max = 100) String by) {
    }

    private final CrewService service;

    public CrewController(CrewService service) {
        this.service = service;
    }

    @GetMapping
    public List<CrewView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(CrewView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@PathVariable @NotBlank @Size(max = 100) String sheet, @Valid @RequestBody CrewForm body) {
        service.add(sheet.trim(), body.name(), body.leadId(), body.by().trim());
    }

    @PostMapping("/{crewId}/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addMember(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long crewId,
            @Valid @RequestBody MemberForm body) {
        service.addMember(sheet.trim(), crewId, body.personId(), body.by().trim());
    }
}
