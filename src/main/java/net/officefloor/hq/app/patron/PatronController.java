package net.officefloor.hq.app.patron;

import net.officefloor.hq.app.role.RoleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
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

/** The patrons on a sheet: list who backs whom, and name a patron for a person. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class PatronController {

    /** The person to name as patron, and who names them. */
    public record PatronForm(@NotNull Long patronId, @NotBlank @Size(max = 100) String user) {}

    /** One patron of one person. */
    public record PatronView(Long id, Long personId, Long patronId) {
        static PatronView of(Patron p) {
            return new PatronView(p.getId(), p.getPersonId(), p.getPatronId());
        }
    }

    private final PatronService service;

    private final RoleService roles;

    public PatronController(PatronService service, RoleService roles) {
        this.roles = roles;
        this.service = service;
    }

    @GetMapping("/patrons")
    public List<PatronView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(PatronView::of).toList();
    }

    @PostMapping("/people/{personId}/patrons")
    @ResponseStatus(HttpStatus.CREATED)
    public PatronView add(@PathVariable String sheetId, @PathVariable Long personId,
                          @Valid @RequestBody PatronForm form) {
        roles.requireEditor(sheetId, form.user());
        return PatronView.of(service.add(sheetId, form.user(), personId, form.patronId()));
    }

    /** A patron named twice at once by two users: the second is refused like any repeat. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void alreadyNamed() {}
}
