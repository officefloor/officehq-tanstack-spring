package net.officefloor.hq.app.role;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads the sheet's delegations of the steward role: who acts as a steward now, and for whom. */
@Component
public class Delegations {

    private final DelegationRepository delegations;
    private final SheetRepository sheets;

    public Delegations(DelegationRepository delegations, SheetRepository sheets) {
        this.delegations = delegations;
        this.sheets = sheets;
    }

    /** The sheet's delegations, in the order they were made. */
    @Transactional(readOnly = true)
    public List<Delegation> list(String sheetId) {
        return delegations.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** The steward who delegated the steward role to the user for a range the sheet's today is
     *  inside (the latest such delegation); empty when none is in force. */
    @Transactional(readOnly = true)
    public Optional<String> delegatorOf(String sheetId, String user) {
        if (sheetId == null || user == null) {
            return Optional.empty();
        }
        LocalDate today = sheets.findById(sheetId).map(s -> s.getToday()).orElse(null);
        if (today == null) {
            return Optional.empty();
        }
        return delegations.findBySheetIdAndUserNameOrderByIdDesc(sheetId, user).stream()
                .filter(d -> d.covers(today)).map(Delegation::getSteward).findFirst();
    }
}
