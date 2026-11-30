package net.officefloor.hq.app.crew;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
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

    /** A crew to add with its lead (a person's id), by the signed-in user; a blank or taken name is
     *  refused by the service. */
    public record CrewRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String name, Long leadId) {
    }

    /** A person to add to the named crew, by the signed-in user. */
    public record MemberRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String crew, Long personId) {
    }

    public record MemberView(Long personId, String name) {
    }

    /** A crew: its name, its lead's id and name, its members, and its due-total with two decimals. */
    public record CrewView(String name, Long leadId, String lead, List<MemberView> members, String dueTotal) {
        static CrewView of(CrewService.Listed c) {
            return new CrewView(c.name(), c.leadId(), c.lead() == null ? "" : c.lead(),
                    c.members().stream().map(m -> new MemberView(m.personId(), m.name())).toList(),
                    c.dueTotal().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
        }
    }

    /** The crew added: its name. */
    public record AddedCrew(String name) {
    }

    private final CrewService service;

    public CrewController(CrewService service) {
        this.service = service;
    }

    @GetMapping
    public List<CrewView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim()).stream().map(CrewView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AddedCrew add(@PathVariable String sheetId, @Valid @RequestBody CrewRequest request) {
        return new AddedCrew(service.add(sheetId.trim(), request.user().trim(), request.name(), request.leadId())
                .getName());
    }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addMember(@PathVariable String sheetId, @Valid @RequestBody MemberRequest request) {
        service.addMember(sheetId.trim(), request.user().trim(), request.crew(), request.personId());
    }
}
