package net.officefloor.hq.app.access;

import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Who acts as a steward by delegation: a user with a delegation whose range holds the sheet's
 *  today. Reads only the store (no audit), so the audit sink itself may ask it. */
@Component
public class Delegations {

    private final DelegationRepository delegations;
    private final RoleRepository roles;
    private final SheetRepository sheets;

    public Delegations(DelegationRepository delegations, RoleRepository roles, SheetRepository sheets) {
        this.delegations = delegations;
        this.roles = roles;
        this.sheets = sheets;
    }

    /** Whether the user is assigned the steward role on the sheet. */
    @Transactional(readOnly = true)
    public boolean isSteward(String sheetId, String user) {
        return user != null && roles.findBySheetIdAndUser(sheetId, user.trim())
                .map(a -> a.getRole() == Role.steward).orElse(false);
    }

    /** The steward on whose behalf the user acts now: the one who made the latest delegation to the
     *  user whose range holds the sheet's today; null when none does, or the user is a steward
     *  in their own right. */
    @Transactional(readOnly = true)
    public String actingFor(String sheetId, String user) {
        if (user == null || sheetId == null) {
            return null;
        }
        String name = user.trim();
        var sheet = sheets.findById(sheetId).orElse(null);
        if (sheet == null || isSteward(sheetId, name)) {
            return null;
        }
        return delegations.findBySheetIdAndUserOrderByIdDesc(sheetId, name).stream()
                .filter(d -> d.covers(sheet.getToday()))
                .map(Delegation::getSteward)
                .findFirst().orElse(null);
    }
}
