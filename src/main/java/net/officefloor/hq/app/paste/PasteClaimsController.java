package net.officefloor.hq.app.paste;

import net.officefloor.hq.app.role.RoleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The paste box: lines of name,amount,date,note become DRAFT claims (see {@link PasteClaimsService}). */
@RestController
@RequestMapping("/api/sheets/{sheetId}/claims/paste")
public class PasteClaimsController {

    /** The pasted text, one claim per line. */
    public record PasteForm(@NotNull @Size(max = 200_000) String text, @NotBlank @Size(max = 100) String user) {}

    /** How many claims the paste added. */
    public record Result(int added) {}

    private final PasteClaimsService service;

    private final RoleService roles;

    public PasteClaimsController(PasteClaimsService service, RoleService roles) {
        this.roles = roles;
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result paste(@PathVariable String sheetId, @Valid @RequestBody PasteForm form) {
        roles.requireEditor(sheetId, form.user());
        return new Result(service.paste(sheetId, form.user(), form.text()).size());
    }
}
