package net.officefloor.hq.app.plans;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's plans, add one to a person, and generate the plans' claims. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class PlanController {

    private final PlanService plans;
    private final CurrentUser currentUser;

    public PlanController(PlanService plans, CurrentUser currentUser) {
        this.plans = plans;
        this.currentUser = currentUser;
    }

    @GetMapping("/plans")
    public List<PlanView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return plans.views(sheetId);
    }

    /** Add a plan to the person; a bad amount, interval or date, or an end before the start, is 400. */
    @PostMapping("/people/{personId}/plans")
    public PlanView add(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody PlanRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return plans.addedView(sheetId, plans.add(sheetId, user, personId, request));
    }

    /** Pause the plan from the sheet's today; one already paused is refused (409). */
    @PostMapping("/plans/{planId}/pause")
    public PlanView pause(@PathVariable String sheetId, @PathVariable long planId, HttpSession session) {
        String user = currentUser.require(session);
        return plans.setPaused(sheetId, user, planId, true);
    }

    /** Resume the paused plan from the sheet's today; one not paused is refused (409). */
    @PostMapping("/plans/{planId}/resume")
    public PlanView resume(@PathVariable String sheetId, @PathVariable long planId, HttpSession session) {
        String user = currentUser.require(session);
        return plans.setPaused(sheetId, user, planId, false);
    }

    /** Change the plan's amount from the sheet's today; a bad amount is 400. */
    @PostMapping("/plans/{planId}/amount")
    public PlanView changeAmount(@PathVariable String sheetId, @PathVariable long planId,
            @Valid @RequestBody PlanAmountRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return plans.changeAmount(sheetId, user, planId, request);
    }

    /** Make the DRAFT claims every plan is due by the sheet's today; how many were made. */
    @PostMapping("/plans/generate")
    public GenerateResult generate(@PathVariable String sheetId, HttpSession session) {
        String user = currentUser.require(session);
        return new GenerateResult(plans.generate(sheetId, user));
    }
}
