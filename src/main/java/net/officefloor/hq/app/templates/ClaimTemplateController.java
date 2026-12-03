package net.officefloor.hq.app.templates;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.claims.ClaimView;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List and save the sheet's claim templates, and add a claim from one. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimTemplateController {

    private final ClaimTemplateService templates;
    private final ClaimService claims;
    private final CurrentUser currentUser;

    public ClaimTemplateController(ClaimTemplateService templates, ClaimService claims, CurrentUser currentUser) {
        this.templates = templates;
        this.claims = claims;
        this.currentUser = currentUser;
    }

    @GetMapping("/templates")
    public List<TemplateView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return templates.views(sheetId);
    }

    /** Save a template; a blank name or an amount the claim form would refuse is 400. */
    @PostMapping("/templates")
    public TemplateView save(@PathVariable String sheetId, @Valid @RequestBody TemplateRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return TemplateView.of(templates.save(sheetId, user, request));
    }

    /** Add a DRAFT claim to the person from a template, under the claim form's rules. */
    @PostMapping("/people/{personId}/claims/from-template")
    public ClaimView addClaim(@PathVariable String sheetId, @PathVariable long personId,
            @RequestBody FromTemplateRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(templates.addClaim(sheetId, user, personId, request.template()));
    }
}
