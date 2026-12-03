package net.officefloor.hq.app.periods;

import jakarta.servlet.http.HttpSession;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Paste opening balances, all or none. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/openings")
public class OpeningController {

    private final OpeningService openings;
    private final CurrentUser currentUser;

    public OpeningController(OpeningService openings, CurrentUser currentUser) {
        this.openings = openings;
        this.currentUser = currentUser;
    }

    @PostMapping("/import")
    public OpeningImportResult importOpenings(@PathVariable String sheetId, @RequestBody OpeningImportRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return new OpeningImportResult(openings.importOpenings(sheetId, user, request.text()));
    }
}
