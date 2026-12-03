package net.officefloor.hq.app.statements;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Each person's statement summary, and taking a statement of a person. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class StatementController {

    private final StatementService statements;
    private final CurrentUser currentUser;

    public StatementController(StatementService statements, CurrentUser currentUser) {
        this.statements = statements;
        this.currentUser = currentUser;
    }

    @GetMapping("/statements")
    public List<StatementSummary> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return statements.summaries(sheetId);
    }

    @PostMapping("/people/{personId}/statement")
    public StatementSummary take(@PathVariable String sheetId, @PathVariable long personId,
            @RequestBody(required = false) StatementRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return statements.take(sheetId, user, personId, request == null ? null : request.asOf());
    }

    @PostMapping("/people/{personId}/statement/cancel")
    public StatementSummary cancel(@PathVariable String sheetId, @PathVariable long personId, HttpSession session) {
        String user = currentUser.require(session);
        return statements.cancel(sheetId, user, personId);
    }
}
