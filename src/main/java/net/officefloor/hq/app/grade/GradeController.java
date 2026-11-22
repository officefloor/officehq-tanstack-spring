package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.person.Grade;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/grades")
@Validated
public class GradeController {

    /** Who retires the grade. */
    public record RetireRequest(@NotBlank @Size(max = 100) String user) {
    }

    /** Who adds the grade and its code. */
    public record AddRequest(@NotBlank @Size(max = 100) String user, @NotNull @Size(max = 100) String grade) {
    }

    /** Who merges, the grade merged and the grade its people are given. */
    public record MergeRequest(@NotBlank @Size(max = 100) String user, @NotNull Grade from, @NotNull Grade into) {
    }

    private final GradeService service;
    private final GradeMergeService merges;

    public GradeController(GradeService service, GradeMergeService merges) {
        this.service = service;
        this.merges = merges;
    }

    /** Merges a grade into another (stewards only; not into itself); reports how many people were moved. */
    @PostMapping("/merge")
    public GradeMergeService.Result merge(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid MergeRequest request) {
        return merges.merge(sheet, request.user(), request.from(), request.into());
    }

    /** Every grade with whether it is retired on the sheet. */
    @GetMapping
    public List<GradeService.GradeState> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet);
    }

    /** Adds a grade to the sheet; a malformed code or one already a grade is refused. The grades as they now stand are returned. */
    @PostMapping
    public List<GradeService.GradeState> add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid AddRequest request) {
        service.add(sheet, request.user(), request.grade());
        return service.list(sheet);
    }

    /** Retires a grade; a grade already retired is refused. The grades as they now stand are returned. */
    @PostMapping("/{grade}/retire")
    public List<GradeService.GradeState> retire(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotNull Grade grade, @RequestBody @Valid RetireRequest request) {
        service.retire(sheet, request.user(), grade);
        return service.list(sheet);
    }
}
