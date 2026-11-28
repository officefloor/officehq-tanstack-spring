package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.person.GradeMergeService;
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

    /** A grade as the screen shows it: its code and whether it is retired. */
    public record GradeView(String grade, boolean retired) {
    }

    /** The retire-grade form: the grade and who acts. */
    public record RetireForm(@NotBlank @Size(max = 10) String grade, @NotBlank @Size(max = 100) String by) {
    }

    /** The add-grade form: the grade's code and who acts. */
    public record AddForm(@NotBlank @Size(max = 10) String grade, @NotBlank @Size(max = 100) String by) {
    }

    /** The merge-grade form: the grade merged, the grade it is merged into, and who acts. */
    public record MergeForm(@NotBlank @Size(max = 10) String from, @NotBlank @Size(max = 10) String into,
            @NotBlank @Size(max = 100) String by) {
    }

    /** How many people a merge gave the other grade. */
    public record MergeResult(int merged) {
    }

    private final GradeService service;
    private final GradeMergeService merges;

    public GradeController(GradeService service, GradeMergeService merges) {
        this.service = service;
        this.merges = merges;
    }

    @GetMapping
    public List<GradeView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        List<String> retired = service.retired(sheet.trim());
        return service.grades(sheet.trim()).stream().map(g -> new GradeView(g, retired.contains(g))).toList();
    }

    @PostMapping
    public List<GradeView> add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody AddForm body) {
        service.add(sheet.trim(), body.grade().trim(), body.by().trim());
        return list(sheet);
    }

    @PostMapping("/retire")
    public List<GradeView> retire(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody RetireForm body) {
        service.retire(sheet.trim(), body.grade().trim(), body.by().trim());
        return list(sheet);
    }

    @PostMapping("/merge")
    public MergeResult merge(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody MergeForm body) {
        return new MergeResult(merges.merge(sheet.trim(), body.from().trim(), body.into().trim(), body.by().trim()));
    }
}
