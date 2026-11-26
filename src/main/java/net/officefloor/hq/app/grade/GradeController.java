package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's grades: list them with whether each is retired, and retire one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/grades")
public class GradeController {

    public record RetireForm(@NotBlank @Size(max = 10) String grade, @NotBlank @Size(max = 100) String user) {}

    private final GradeService service;
    private final RoleService roles;

    public GradeController(GradeService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @GetMapping
    public List<GradeService.GradeState> list(@PathVariable String sheetId) {
        return service.list(sheetId);
    }

    @PostMapping("/retire")
    public GradeService.GradeState retire(@PathVariable String sheetId, @Valid @RequestBody RetireForm form) {
        roles.requireEditor(sheetId, form.user());
        return service.retire(sheetId, form.user(), form.grade());
    }
}
