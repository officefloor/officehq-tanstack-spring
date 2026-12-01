package net.officefloor.hq.app.access;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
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
        return view(access.clerkLimit(sheetId), access.floor(sheetId), access.terms(sheetId),
                access.latePct(sheetId), access.policyDate(sheetId), access.periodNumberingFrom(sheetId));
    }

    @PutMapping("/settings")
    public SettingsView save(@PathVariable String sheetId, @Valid @RequestBody SettingsRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        access.saveSettings(sheetId, user, request.clerkLimit(), request.floor(), request.terms(),
                request.latePct(), request.policyDate(), request.periodNumberingFrom());
        return settings(sheetId, session);
    }

    private static SettingsView view(BigDecimal limit, BigDecimal floor, int terms, BigDecimal latePct,
            LocalDate policyDate, LocalDate periodNumberingFrom) {
        return new SettingsView(limit == null ? null : limit.toPlainString(), floor.toPlainString(), terms,
                latePct.setScale(2).toPlainString(),
                policyDate == null ? null : policyDate.toString(),
                periodNumberingFrom == null ? null : periodNumberingFrom.toString());
    }
}
