package net.officefloor.hq.app.quickadd;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.claims.ClaimView;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The quick-add bar: a draft claim for a person named by name, added first when new. Signed-in only. */
@RestController
public class QuickAddController {

    private final QuickAddService quickAdd;
    private final ClaimService claims;
    private final CurrentUser currentUser;

    public QuickAddController(QuickAddService quickAdd, ClaimService claims, CurrentUser currentUser) {
        this.quickAdd = quickAdd;
        this.claims = claims;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/sheets/{sheetId}/quick-add")
    public ClaimView add(@PathVariable String sheetId, @Valid @RequestBody QuickAddRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(quickAdd.add(sheetId, user, request.name(), request.amount()));
    }
}
