package net.officefloor.hq.app.access;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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

    /**
     * The role the signed-in user acts in on the sheet (a steward by a delegation covering the
     * sheet's today included); as of a date, the role they had then.
     */
    @GetMapping("/my-role")
    public MyRoleView myRole(@PathVariable String sheetId, HttpSession session) {
        String user = currentUser.require(session);
        return new MyRoleView(access.roleOf(sheetId, user).label());
    }

    @PutMapping("/roles")
    public RoleView setRole(@PathVariable String sheetId, @Valid @RequestBody RoleRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return RoleView.of(access.setRole(sheetId, user, request.user(), request.role()));
    }

    @GetMapping("/delegations")
    public List<DelegationView> delegations(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return access.delegations(sheetId).stream().map(DelegationView::of).toList();
    }

    @PostMapping("/delegations")
    public DelegationView delegate(@PathVariable String sheetId, @Valid @RequestBody DelegationRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return DelegationView.of(access.delegate(sheetId, user, request));
    }

    @GetMapping("/settings")
    public SettingsView settings(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return access.settingsView(sheetId);
    }

    @PutMapping("/settings")
    public SettingsView save(@PathVariable String sheetId, @Valid @RequestBody SettingsRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        access.saveSettings(sheetId, user, request);
        return settings(sheetId, session);
    }
}
