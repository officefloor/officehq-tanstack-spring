package net.officefloor.hq.app.crew;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's crews: list them, add one, and add a member to one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/crews")
public class CrewController {

    public record CrewForm(@NotBlank @Size(max = 100) String name, @NotNull Long leadId,
                           @NotBlank @Size(max = 100) String user) {}

    public record MemberForm(@NotNull Long personId, @NotBlank @Size(max = 100) String user) {}

    private final CrewService service;
    private final RoleService roles;

    public CrewController(CrewService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @GetMapping
    public List<CrewService.CrewLine> list(@PathVariable String sheetId) {
        return service.list(sheetId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CrewService.CrewLine add(@PathVariable String sheetId, @Valid @RequestBody CrewForm form) {
        roles.requireEditor(sheetId, form.user());
        return service.add(sheetId, form.user(), form.name(), form.leadId());
    }

    @PostMapping("/{crew}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public CrewService.CrewLine addMember(@PathVariable String sheetId, @PathVariable String crew,
                                          @Valid @RequestBody MemberForm form) {
        roles.requireEditor(sheetId, form.user());
        return service.addMember(sheetId, form.user(), crew, form.personId());
    }

    /** The same crew or member added twice at once by two users: the second is refused like any repeat. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void alreadyAdded() {}
}
