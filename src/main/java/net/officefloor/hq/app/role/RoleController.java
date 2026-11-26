package net.officefloor.hq.app.role;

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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's roles: list them, and set a user name's role (clerk, steward, viewer or restricted). */
@RestController
@RequestMapping("/api/sheets/{sheetId}/roles")
public class RoleController {

    /** A role as the form submits it: the user name and the role (clerk, steward, viewer or restricted, else 400). */
    public record RoleForm(
            @NotBlank @Size(max = 100) String name,
            @NotNull String role,
            @NotBlank @Size(max = 100) String user) {}

    public record RoleView(String user, String role) {
        static RoleView of(SheetRole r) {
            return new RoleView(r.getUser(), r.getRole().code());
        }
    }

    private final RoleService service;

    public RoleController(RoleService service) {
        this.service = service;
    }

    @GetMapping
    public List<RoleView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(RoleView::of).toList();
    }

    @PutMapping
    public RoleView set(@PathVariable String sheetId, @Valid @RequestBody RoleForm form) {
        Role role = Role.of(form.role().strip());
        if (role == null) {
            throw new UnknownRoleException(form.role());
        }
        service.requireEditor(sheetId, form.user());
        return RoleView.of(service.set(sheetId, form.user(), form.name(), role));
    }

    /** Two users giving the same name its first role at once: the loser is refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void raced() {}

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    static class UnknownRoleException extends RuntimeException {
        UnknownRoleException(String role) {
            super("No role " + role + ": a role is clerk, steward, viewer or restricted");
        }
    }
}
