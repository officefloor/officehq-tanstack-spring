package net.officefloor.hq.app.auditview;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's activity: one line "&lt;user&gt; &lt;EVENT&gt; &lt;count&gt;" per user and event. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/activity")
public class ActivityController {

    private final ActivityService activity;
    private final CurrentUser currentUser;

    public ActivityController(ActivityService activity, CurrentUser currentUser) {
        this.activity = activity;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<String> lines(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return activity.lines(sheetId);
    }
}
