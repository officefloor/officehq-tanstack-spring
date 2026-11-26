package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.person.GradeMergeService;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's grades: list them with whether each is retired, add one, retire one, and merge one into another. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/grades")
public class GradeController {

    public record RetireForm(@NotBlank @Size(max = 10) String grade, @NotBlank @Size(max = 100) String user) {}

    /** A grade to add: its code (checked by the service, so a bad one is refused as the request says). */
    public record AddForm(@Size(max = 100) String grade, @NotBlank @Size(max = 100) String user) {}

    /** A grade to merge into another. */
    public record MergeForm(@NotBlank @Size(max = 10) String from, @NotBlank @Size(max = 10) String into,
                            @NotBlank @Size(max = 100) String user) {}

    private final GradeService service;
    private final RoleService roles;
    private final GradeMergeService merges;

    public GradeController(GradeService service, RoleService roles, GradeMergeService merges) {
        this.service = service;
        this.roles = roles;
        this.merges = merges;
    }

    @GetMapping
    public List<GradeService.GradeState> list(@PathVariable String sheetId) {
        return service.list(sheetId);
    }

    /** Adds a grade: one to three capital letters, not yet a grade (else 400 / 409). */
    @PostMapping
    public GradeService.GradeState add(@PathVariable String sheetId, @Valid @RequestBody AddForm form) {
        roles.requireEditor(sheetId, form.user());
        return service.add(sheetId, form.user(), form.grade());
    }

    @PostMapping("/retire")
    public GradeService.GradeState retire(@PathVariable String sheetId, @Valid @RequestBody RetireForm form) {
        roles.requireEditor(sheetId, form.user());
        return service.retire(sheetId, form.user(), form.grade());
    }

    /**
     * A steward merges a grade into another: everyone on the merged grade today is given the other
     * from the sheet's today, as the person form would. How many people were changed.
     */
    @PostMapping("/merge")
    public GradeMergeService.Result merge(@PathVariable String sheetId, @Valid @RequestBody MergeForm form) {
        return merges.merge(sheetId, form.user(), form.from(), form.into());
    }
}
