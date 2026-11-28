package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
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

    private final GradeService service;

    public GradeController(GradeService service) {
        this.service = service;
    }

    @GetMapping
    public List<GradeView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        List<String> retired = service.retired(sheet.trim());
        return GradeService.GRADES.stream().map(g -> new GradeView(g, retired.contains(g))).toList();
    }

    @PostMapping("/retire")
    public List<GradeView> retire(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody RetireForm body) {
        service.retire(sheet.trim(), body.grade().trim(), body.by().trim());
        return list(sheet);
    }
}
