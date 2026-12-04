package net.officefloor.hq.app.grades;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's grades and retire one. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/grades")
public class GradeController {

    private final GradeService grades;
    private final CurrentUser currentUser;

    public GradeController(GradeService grades, CurrentUser currentUser) {
        this.grades = grades;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<GradeView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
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
}
