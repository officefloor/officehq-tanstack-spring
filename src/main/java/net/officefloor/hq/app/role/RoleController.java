package net.officefloor.hq.app.role;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheet}/roles")
@Validated
public class RoleController {

    /** A user's role as the screen shows it. */
    public record RoleView(String user, String role) {
        static RoleView of(SheetRole r) {
            return new RoleView(r.getUserName(), r.getRole().code());
        }
    }

    /** The role form: a user name and a role (clerk, steward, viewer or restricted). */
    public record RoleForm(
            @NotBlank @Size(max = 100) String user,
            @NotNull @Size(max = 20) String role,
            @NotBlank @Size(max = 100) String by) {

        Role roleValue() {
            return Role.parse(role.trim())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "role must be clerk, steward, viewer or restricted"));
        }
    }

    private final RoleService service;

    public RoleController(RoleService service) {
        this.service = service;
    }

    @GetMapping
    public List<RoleView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(RoleView::of).toList();
    }

    /**
     * The role a user acts in on the sheet's today (a steward by a delegation in force too); under an
     * as-of date, the role they had then.
     */
    @GetMapping("/of/{user}")
    public RoleView of(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String user) {
        return new RoleView(user.trim(), service.roleOf(sheet.trim(), user.trim()).code());
    }

    @PutMapping
    public RoleView set(@PathVariable @NotBlank @Size(max = 100) String sheet, @Valid @RequestBody RoleForm body) {
        return RoleView.of(service.set(sheet.trim(), body.user().trim(), body.roleValue(), body.by().trim()));
    }
}
