package net.officefloor.hq.app.access;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import net.officefloor.hq.app.sheet.Sheet;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's roles and settings: list and set them. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class AccessController {

    private final AccessService access;
    private final CurrentUser currentUser;

    public AccessController(AccessService access, CurrentUser currentUser) {
        this.access = access;
        this.currentUser = currentUser;
    }

    @GetMapping("/roles")
    public List<RoleView> roles(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return access.roles(sheetId).stream().map(RoleView::of).toList();
    }

    @PutMapping("/roles")
    public RoleView setRole(@PathVariable String sheetId, @Valid @RequestBody RoleRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return RoleView.of(access.setRole(sheetId, user, request.user(), request.role()));
    }

    @GetMapping("/settings")
    public SettingsView settings(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        Sheet sheet = access.sheet(sheetId);
        return new SettingsView(sheet.getClerkLimit() == null ? null : sheet.getClerkLimit().toPlainString(),
                sheet.getFloor().toPlainString(), sheet.getTerms(), sheet.getLatePct().setScale(2).toPlainString(),
                sheet.getPolicyDate() == null ? null : sheet.getPolicyDate().toString(),
                sheet.getPeriodNumberingFrom() == null ? null : sheet.getPeriodNumberingFrom().toString(),
                sheet.getGradeTerms("A"), sheet.getGradeTerms("B"), sheet.getGradeTerms("C"),
                sheet.getCap() == null ? null : sheet.getCap().setScale(2).toPlainString());
    }

    @PutMapping("/settings")
    public SettingsView save(@PathVariable String sheetId, @Valid @RequestBody SettingsRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        access.saveSettings(sheetId, user, request.clerkLimit(), request.floor(), request.terms(),
                request.latePct(), request.policyDate(), request.periodNumberingFrom(),
                request.termsA(), request.termsB(), request.termsC(), request.cap());
        return settings(sheetId, session);
    }
}
