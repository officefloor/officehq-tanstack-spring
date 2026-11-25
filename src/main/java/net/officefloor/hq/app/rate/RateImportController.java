package net.officefloor.hq.app.rate;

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

/** The rate import box: lines of grade,rate,from,to each set a rate (see {@link RateImportService}). */
@RestController
@RequestMapping("/api/sheets/{sheetId}/rates/import")
public class RateImportController {

    /** The pasted text, one rate per line. */
    public record ImportForm(@NotNull @Size(max = 200_000) String text, @NotBlank @Size(max = 100) String user) {}

    /** How many rates the import set. */
    public record Result(int set) {}

    private final RateImportService service;
    private final RoleService roles;

    public RateImportController(RateImportService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @PostMapping
    public Result importRates(@PathVariable String sheetId, @Valid @RequestBody ImportForm form) {
        roles.requireEditor(sheetId, form.user());
        return new Result(service.importRates(sheetId, form.user(), form.text()));
    }
}
