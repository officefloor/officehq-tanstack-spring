package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.person.GradeMergeService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's grades: listing them, adding one, retiring one and merging one into another. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}/grades")
public class GradeController {

    public record RetireRequest(@NotNull @Pattern(regexp = GradeService.CODE) String grade) {}

    /** A grade to add: checked by the service (one to three capital letters, not yet a grade). */
    public record AddRequest(@NotNull @Size(max = 100) String grade) {}

    public record MergeRequest(@NotNull @Pattern(regexp = GradeService.CODE) String from,
            @NotNull @Pattern(regexp = GradeService.CODE) String into) {}

    private final GradeService service;
    private final GradeMergeService merges;

    public GradeController(GradeService service, GradeMergeService merges) {
        this.service = service;
        this.merges = merges;
    }

    @GetMapping
    public List<GradeService.GradeState> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.list(sheetId, user.trim());
    }

    /** Adds a grade; refused when not one to three capital letters (400) or already a grade (409). */
    @PostMapping
    public GradeService.GradeState add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid AddRequest body) {
        return service.add(sheetId, user.trim(), body.grade());
    }

    @PostMapping("/retire")
    public GradeService.GradeState retire(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid RetireRequest body) {
        return service.retire(sheetId, user.trim(), body.grade());
    }

    /** Merges a grade into another; only a steward may, never the same grade twice (409). */
    @PostMapping("/merge")
    public GradeMergeService.Result merge(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid MergeRequest body) {
        return merges.merge(sheetId, user.trim(), body.from(), body.into());
    }
}
