package net.officefloor.hq.app.role;

import java.time.LocalDate;
import java.util.Optional;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which steward, if any, a user acts for on a sheet: a user who is not a steward in their own right
 * acts as a steward while the sheet's today is inside a delegation given to them (the latest such
 * delegation names the steward). Every rule that asks for a user's role, and the audit service,
 * ask here.
 */
@Component
public class Delegations {

    private final DelegationRepository delegations;
    private final SheetRoleRepository roles;
    private final SheetRepository sheets;

    public Delegations(DelegationRepository delegations, SheetRoleRepository roles, SheetRepository sheets) {
        this.delegations = delegations;
        this.roles = roles;
        this.sheets = sheets;
    }

    /** The user's own role on the sheet: clerk unless given another (delegation aside). */
    @Transactional(readOnly = true)
    public Role ownRole(String sheetId, String userName) {
        return roles.findBySheetIdAndUserName(sheetId, userName).map(SheetRole::getRole).orElse(Role.CLERK);
    }

    /** The steward the user acts for on the sheet's today, when acting as a steward by delegation. */
    @Transactional(readOnly = true)
    public Optional<String> actingFor(String sheetId, String userName) {
        if (sheetId == null || userName == null || ownRole(sheetId, userName) == Role.STEWARD) {
            return Optional.empty();
        }
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        if (today == null) {
            return Optional.empty();
        }
        return delegations.findBySheetIdAndUserNameOrderByIdDesc(sheetId, userName).stream()
                .filter(d -> d.covers(today)).map(Delegation::getSteward).findFirst();
    }
}
