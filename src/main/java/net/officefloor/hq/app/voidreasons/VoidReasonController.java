package net.officefloor.hq.app.voidreasons;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's void reasons and add one. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/void-reasons")
public class VoidReasonController {

    private final VoidReasonService reasons;
    private final CurrentUser currentUser;

    public VoidReasonController(VoidReasonService reasons, CurrentUser currentUser) {
        this.reasons = reasons;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<VoidReasonView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return reasons.views(sheetId);
    }

    /** Add a void reason; blank is 400, one already on the list 409. */
    @PostMapping
    public VoidReasonView add(@PathVariable String sheetId, @RequestBody VoidReasonRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return VoidReasonView.of(reasons.add(sheetId, user, request.reason()));
    }
}
