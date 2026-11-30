package net.officefloor.hq.app.access;

import net.officefloor.hq.app.sheet.SheetArchivedException;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Refuses every change by a viewer, and every change to an archived sheet: a viewer sees the
 *  sheet and may change nothing on it; an archived sheet stays visible and takes no change. */
@Component
public class ViewerGuard {

    private final RoleRepository roles;
    private final Delegations delegations;
    private final SheetRepository sheets;

    public ViewerGuard(RoleRepository roles, Delegations delegations, SheetRepository sheets) {
        this.sheets = sheets;
        this.roles = roles;
        this.delegations = delegations;
    }

    /** Whether the user is a viewer on the sheet (and not acting as a steward by a delegation). */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheetId, String user) {
        return user != null && roles.findBySheetIdAndUser(sheetId, user.trim())
                .map(a -> a.getRole() == Role.viewer).orElse(false)
                && delegations.actingFor(sheetId, user) == null;
    }

    /** Whether the sheet is archived. */
    @Transactional(readOnly = true)
    public boolean isArchived(String sheetId) {
        return sheetId != null && sheets.findById(sheetId).map(s -> s.isArchived()).orElse(false);
    }

    /** Refuse the change (writing nothing) when the sheet is archived. */
    public void requireNotArchived(String sheetId) {
        if (isArchived(sheetId)) {
            throw new SheetArchivedException(sheetId);
        }
    }

    /** Refuse the change (writing nothing) when the sheet is archived or the user is a viewer on it. */
    public void requireEditor(String sheetId, String user) {
        requireNotArchived(sheetId);
        if (isViewer(sheetId, user)) {
            throw new ActionRefusedException("A viewer may not change anything");
        }
    }
}
