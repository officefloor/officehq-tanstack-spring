package net.officefloor.hq.app.auditview;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's audit lines as the file holds them, newest first, optionally about one person. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/audit")
public class AuditViewController {

    private final AuditViewService view;
    private final CurrentUser currentUser;

    public AuditViewController(AuditViewService view, CurrentUser currentUser) {
        this.view = view;
        this.currentUser = currentUser;
    }

    /** The claim's timeline: the audit lines about it, newest first. */
    @GetMapping("/claims/{claimId}")
    public List<String> claimLines(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        currentUser.require(session);
        return view.claimLines(sheetId, claimId);
    }

    @GetMapping
    public List<String> lines(@PathVariable String sheetId, @RequestParam(defaultValue = "") String name,
            HttpSession session) {
        currentUser.require(session);
        return view.lines(sheetId, name);
    }
}
