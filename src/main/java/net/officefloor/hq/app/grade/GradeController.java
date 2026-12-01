package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/grades")
public class GradeController {

    public record RetireRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 10) String grade) {
    }

    /** A grade and whether it is retired on the sheet. */
    public record GradeView(String grade, boolean retired) {
    }

    private final GradeService service;

    public GradeController(GradeService service) {
        this.service = service;
    }

    @GetMapping
    public List<GradeView> list(@PathVariable String sheetId) {
        List<String> retired = service.retired(sheetId.trim());
        return service.grades(sheetId.trim()).stream().map(g -> new GradeView(g, retired.contains(g))).toList();
    }

    /** A grade to add: a code of one to three capital letters, checked by the service. */
    public record AddRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 20) String grade) {
    }

    @PostMapping
    public GradeView add(@PathVariable String sheetId, @Valid @RequestBody AddRequest request) {
        return new GradeView(service.add(sheetId.trim(), request.user().trim(), request.grade()), false);
    }

    @PostMapping("/retire")
    public GradeView retire(@PathVariable String sheetId, @Valid @RequestBody RetireRequest request) {
        return new GradeView(service.retire(sheetId.trim(), request.user().trim(), request.grade()), true);
    }
}
