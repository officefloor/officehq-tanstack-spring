package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/grades")
public class GradeController {

    /** A grade to retire. */
    public record RetireRequest(@Size(max = 20) String grade, @NotBlank @Size(max = 200) String user) {
    }

    /** One of the sheet's grades and whether it is retired. */
    public record GradeView(String grade, boolean retired) {
    }

    private final GradeService service;
    private final AccessService access;

    public GradeController(GradeService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** The sheet's grades, in order, each with whether it is retired. */
    @GetMapping
    public List<GradeView> list(@PathVariable String sheetId) {
        Set<String> retired = service.retired(sheetId);
        return GradeService.GRADES.stream().map(g -> new GradeView(g, retired.contains(g))).toList();
    }

    /** Retire a grade on the sheet. */
    @PostMapping("/retire")
    public List<GradeView> retire(@PathVariable String sheetId, @Valid @RequestBody RetireRequest request) {
        access.requireEditor(sheetId, request.user());
        service.retire(sheetId, request.grade(), request.user());
        return list(sheetId);
    }
}
