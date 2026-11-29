package net.officefloor.hq.app.crews;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's crews: added from a form by name and lead, and members added to each from its row. */
@RestController
@RequestMapping("/api/sheets/{sheet}/crews")
public class CrewController {

    public record CrewForm(@Size(max = 200) String name, @NotNull Long leadId) {}

    public record MemberForm(@NotNull @Size(max = 200) String crew, @NotNull Long personId) {}

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final CrewService service;

    public CrewController(CrewService service) {
        this.service = service;
    }

    @GetMapping
    public List<CrewService.CrewView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.list(sheet);
    }

    @PostMapping
    public List<CrewService.CrewView> add(@PathVariable @Pattern(regexp = ID) String sheet,
                                          @Valid @RequestBody CrewForm body, HttpSession session) {
        service.add(sheet, CurrentUser.require(session), body.name(), body.leadId());
        return service.list(sheet);
    }

    @PostMapping("/members")
    public List<CrewService.CrewView> addMember(@PathVariable @Pattern(regexp = ID) String sheet,
                                                @Valid @RequestBody MemberForm body, HttpSession session) {
        service.addMember(sheet, CurrentUser.require(session), body.crew(), body.personId());
        return service.list(sheet);
    }

    /** An add that raced another to the same crew or member: refused, nothing written. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> refused(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}
