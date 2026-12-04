package net.officefloor.hq.app.delegation;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.settings.SheetRoleRepository;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SheetRole;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Delegations of the steward role: a steward (by the role set on the sheet, not by a delegation)
 * hands the role to a user name from a date to a date, inclusive. While the sheet's today is inside
 * the range, that user acts as a steward in every rule, on behalf of the steward who delegated.
 */
@Service
public class DelegationService {

    private final DelegationRepository delegations;
    private final SheetRoleRepository roles;
    private final SheetRepository sheetRepository;
    private final SheetService sheets;
    private final Audit audit;

    public DelegationService(DelegationRepository delegations, SheetRoleRepository roles,
            SheetRepository sheetRepository, SheetService sheets, Audit audit) {
        this.delegations = delegations;
        this.roles = roles;
        this.sheetRepository = sheetRepository;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's delegations, in the order made. */
    @Transactional
    public List<Delegation> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return delegations.findBySheetIdOrderByIdAsc(sheetId);
    }

    /**
     * Delegate the steward role to a user name from a date to a date (null: the sheet's today).
     * Refused (403) unless the user is a steward; refused (400) when the to-date is before the from-date.
     */
    @Transactional
    public Delegation delegate(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        LocalDate today = sheets.today(sheetId, user);
        if (!isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can delegate the steward role");
        }
        LocalDate f = from == null ? today : from;
        LocalDate t = to == null ? today : to;
        if (t.isBefore(f)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The to-date is before the from-date");
        }
        Delegation saved = delegations.saveAndFlush(new Delegation(sheetId, name, user, f, t));
        audit.change("DELEGATED", sheetId, user, "user=" + name, "from=" + f, "to=" + t);
        return saved;
    }

    /**
     * The steward a user name acts for on the sheet today: the one whose delegation covering the
     * sheet's today was made last; empty when none covers it, or when the user holds the steward
     * role themselves.
     */
    @Transactional(readOnly = true)
    public Optional<String> actingFor(String sheetId, String user) {
        if (isSteward(sheetId, user)) {
            return Optional.empty();
        }
        LocalDate today = sheetRepository.findById(sheetId).map(s -> s.getToday()).orElse(null);
        if (today == null) {
            return Optional.empty();
        }
        return delegations.findBySheetIdAndUserNameOrderByIdDesc(sheetId, user).stream()
                .filter(d -> d.covers(today)).map(Delegation::getByUser).findFirst();
    }

    /** Whether the user name holds the steward role on the sheet itself (not by a delegation). */
    private boolean isSteward(String sheetId, String user) {
        return roles.findBySheetIdAndUserName(sheetId, user).map(SheetRole::getRole)
                .filter(r -> r == Role.STEWARD).isPresent();
    }
}
