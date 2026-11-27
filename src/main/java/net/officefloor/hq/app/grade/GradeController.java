package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.person.GradeMergeService;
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

    /** A grade to add, and who asks. */
    public record AddRequest(@Size(max = 20) String grade, @NotBlank @Size(max = 200) String user) {
    }

    /** A grade to merge into another, and who asks. */
    public record MergeRequest(@Size(max = 20) String from, @Size(max = 20) String into,
            @NotBlank @Size(max = 200) String user) {
    }

    /** The merge done: the grades and how many people were given the other grade. */
    public record MergeView(String from, String into, int people) {
    }

    /** One of the sheet's grades and whether it is retired. */
    public record GradeView(String grade, boolean retired) {
    }

    private final GradeService service;
    private final AccessService access;
    private final GradeMergeService merges;

    public GradeController(GradeService service, AccessService access, GradeMergeService merges) {
        this.service = service;
        this.merges = merges;
        this.access = access;
    }

    /** The sheet's grades, in order, each with whether it is retired. */
    @GetMapping
    public List<GradeView> list(@PathVariable String sheetId) {
        Set<String> retired = service.retired(sheetId);
        return service.grades(sheetId).stream().map(g -> new GradeView(g, retired.contains(g))).toList();
    }

    /** Add a grade to the sheet. */
    @PostMapping
    public List<GradeView> add(@PathVariable String sheetId, @Valid @RequestBody AddRequest request) {
        access.requireEditor(sheetId, request.user());
        service.add(sheetId, request.grade(), request.user());
        return list(sheetId);
    }

    /** Retire a grade on the sheet. */
    @PostMapping("/retire")
    public List<GradeView> retire(@PathVariable String sheetId, @Valid @RequestBody RetireRequest request) {
        access.requireEditor(sheetId, request.user());
        service.retire(sheetId, request.grade(), request.user());
        return list(sheetId);
    }

    /** Merge a grade into another (a steward only): each person on it today is given the other from today. */
    @PostMapping("/merge")
    public MergeView merge(@PathVariable String sheetId, @Valid @RequestBody MergeRequest request) {
        int n = merges.merge(sheetId, request.from(), request.into(), request.user());
        return new MergeView(request.from().strip(), request.into().strip(), n);
    }
}
