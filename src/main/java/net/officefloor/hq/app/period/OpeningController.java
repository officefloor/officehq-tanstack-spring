package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The opening-balance paste: lines of name,period,amount (see {@link OpeningService}); any bad line refuses it (422). */
@RestController
@RequestMapping("/api/sheets/{sheetId}/openings/paste")
public class OpeningController {

    /** The pasted text, one opening per line. */
    public record PasteForm(@NotNull @Size(max = 200_000) String text, @NotBlank @Size(max = 100) String user) {}

    /** How many lines went through. */
    public record Result(int added) {}

    private final OpeningService service;
    private final RoleService roles;

    public OpeningController(OpeningService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @PostMapping
    public Result paste(@PathVariable String sheetId, @Valid @RequestBody PasteForm form) {
        roles.requireEditor(sheetId, form.user());
        return new Result(service.paste(sheetId, form.user(), form.text()));
    }
}
