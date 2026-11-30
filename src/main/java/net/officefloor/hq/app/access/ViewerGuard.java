package net.officefloor.hq.app.access;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Refuses every change by a viewer: a viewer sees the sheet and may change nothing on it. */
@Component
public class ViewerGuard {

    private final RoleRepository roles;

    public ViewerGuard(RoleRepository roles) {
        this.roles = roles;
    }

    /** Whether the user is a viewer on the sheet. */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheetId, String user) {
        return user != null && roles.findBySheetIdAndUser(sheetId, user.trim())
                .map(a -> a.getRole() == Role.viewer).orElse(false);
    }

    /** Refuse the change (writing nothing) when the user is a viewer on the sheet. */
    public void requireEditor(String sheetId, String user) {
        if (isViewer(sheetId, user)) {
            throw new ActionRefusedException("A viewer may not change anything");
        }
    }
}
