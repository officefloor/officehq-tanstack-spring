package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.sheet.Sheet;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/grades")
public class GradeController {

    public record RetireRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 20) String grade) {
    }

    public record AddRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 20) String grade) {
    }

    /** One grade and whether it is retired on the sheet. */
    public record GradeView(String grade, boolean retired) {
    }

    private final GradeService service;

    public GradeController(GradeService service) {
        this.service = service;
    }

    /** Every grade, in order, each with whether it is retired. */
    @GetMapping
    public List<GradeView> list(@PathVariable String sheetId) {
        String id = sheetId.trim();
        return views(service.grades(id), service.retired(id));
    }

    /** Add a grade; answers every grade, as listed. */
    @PostMapping
    public List<GradeView> add(@PathVariable String sheetId, @Valid @RequestBody AddRequest request) {
        Sheet sheet = service.add(sheetId.trim(), request.user().trim(), request.grade());
        return views(sheet.gradeList(), sheet.retiredGradeList());
    }

    @PostMapping("/retire")
    public List<GradeView> retire(@PathVariable String sheetId, @Valid @RequestBody RetireRequest request) {
        Sheet sheet = service.retire(sheetId.trim(), request.user().trim(), request.grade());
        return views(sheet.gradeList(), sheet.retiredGradeList());
    }

    private static List<GradeView> views(List<String> grades, List<String> retired) {
        return grades.stream().map(g -> new GradeView(g, retired.contains(g))).toList();
    }
}
