package net.officefloor.hq.app.access;

import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which delegation of the steward role, if any, a user acts under on a sheet: one whose range
 * holds the sheet's today. Read by the access rules (the user then acts as a steward) and by the
 * audit (each change line of that user then ends with for=&lt;delegator&gt;).
 */
@Component
public class Delegations {

    private final DelegationRepository delegations;
    private final SheetRepository sheets;

    public Delegations(DelegationRepository delegations, SheetRepository sheets) {
        this.delegations = delegations;
        this.sheets = sheets;
    }

    /** The latest delegation to the user in force on the sheet's today; empty when none. */
    @Transactional(readOnly = true)
    public Optional<Delegation> inForce(String sheet, String user) {
        if (sheet == null || user == null) {
            return Optional.empty();
        }
        List<Delegation> mine = delegations.findBySheetIdAndUserNameOrderByIdDesc(sheet, user.strip());
        if (mine.isEmpty()) {
            return Optional.empty();
        }
        var today = sheets.findById(sheet).map(s -> s.getToday()).orElse(null);
        return mine.stream().filter(d -> d.covers(today)).findFirst();
    }
}
