package net.officefloor.hq.app.role;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Delegation of the steward role: while the sheet's today is within a delegation's range, its user
 * acts as a steward in every rule, and every audit line of a change they make ends with
 * {@code for=<the steward who delegated>}.
 */
@Service
public class DelegationService implements Audit.ActingFor {

    private final DelegationRepository delegations;
    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final Audit audit;

    public DelegationService(DelegationRepository delegations, SheetRoleRepository roles, SheetService sheets,
            Audit audit) {
        this.delegations = delegations;
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** A sheet's delegations, in the order they were given. */
    @Transactional(readOnly = true)
    public List<Delegation> list(String sheetId) {
        return delegations.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** The delegation a user acts under on the sheet's today, if any (the latest given wins). */
    @Transactional(readOnly = true)
    public Optional<Delegation> active(String sheetId, String user) {
        List<Delegation> given = delegations.findBySheetIdAndUserNameOrderByIdDesc(sheetId, user);
        if (given.isEmpty()) {
            return Optional.empty();
        }
        LocalDate today = sheets.today(sheetId);
        return given.stream().filter(d -> d.covers(today)).findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public String actingFor(String sheetId, String user) {
        return active(sheetId, user).map(Delegation::getSteward).orElse(null);
    }

    /**
     * Delegate the steward role to a user. Only a steward (by role, not by a delegation) may delegate,
     * and the to-date may not be before the from-date (none: the sheet's today).
     */
    @Transactional
    public Delegation delegate(String sheetId, String user, LocalDate from, LocalDate to, String by) {
        sheets.load(sheetId);
        Role byRole = roles.findBySheetIdAndUserName(sheetId, by).map(SheetRole::getRole).orElse(Role.CLERK);
        if (byRole != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward may delegate");
        }
        LocalDate start = from == null ? sheets.today(sheetId) : from;
        if (to == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a to-date is required");
        }
        if (to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "to must be on or after from");
        }
        Delegation saved = delegations.saveAndFlush(new Delegation(sheetId, user, start, to, by));
        audit.change("DELEGATED", sheetId, by, "user", user, "from", start, "to", to);
        return saved;
    }
}
