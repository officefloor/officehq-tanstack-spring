package net.officefloor.hq.app.grades;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import net.officefloor.hq.app.people.PersonService;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's grades, add one, retire one and merge one into another. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/grades")
public class GradeController {

    private final GradeService grades;
    private final CurrentUser currentUser;
    private final PersonService people;

    public GradeController(GradeService grades, CurrentUser currentUser, PersonService people) {
        this.grades = grades;
        this.people = people;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<GradeView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return grades.views(sheetId);
    }

    /** Add a grade: not one to three capital letters is 400, one already a grade 409. */
    @PostMapping
    public List<GradeView> add(@PathVariable String sheetId, @RequestBody GradeRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        grades.add(sheetId, user, request.grade());
        return grades.views(sheetId);
    }

    /** Retire a grade; one not on the sheet is 400, one already retired 409. */
    @PostMapping("/retire")
    public List<GradeView> retire(@PathVariable String sheetId, @RequestBody GradeRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        grades.retire(sheetId, user, request.grade());
        return grades.views(sheetId);
    }

    /**
     * A steward merges a grade into another: everyone whose grade in force today is the merged
     * grade is moved to the other, every grade record of theirs on it, whatever its date, becoming
     * the other. Not a steward 403, the same grade twice 409.
     */
    @PostMapping("/merge")
    public GradeMergeResult merge(@PathVariable String sheetId, @RequestBody GradeMergeRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        int changed = people.mergeGrade(sheetId, user, request.from(), request.into());
        return new GradeMergeResult(request.from().strip(), request.into().strip(), changed);
    }
}
