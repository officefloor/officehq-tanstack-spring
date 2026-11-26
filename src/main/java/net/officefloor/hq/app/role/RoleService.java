package net.officefloor.hq.app.role;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the roles on a sheet: lists them, sets a user's role, and tells the role of any name. A
 * steward may delegate the steward role to a user for a range of dates: while the sheet's today is
 * inside it, the user acts as a steward in every rule, for the steward who delegated.
 */
@Service
public class RoleService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final DelegationRepository delegations;
    private final Audit audit;

    public RoleService(SheetRoleRepository roles, DelegationRepository delegations, SheetService sheets, Audit audit) {
        this.roles = roles;
        this.delegations = delegations;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<SheetRole> list(String sheetId) {
        sheets.get(sheetId);
        return roles.findBySheetIdOrderByUserAsc(sheetId);
    }

    @Transactional
    public SheetRole set(String sheetId, String by, String user, Role role) {
        sheets.get(sheetId);
        String name = user.strip();
        SheetRole held = roles.findBySheetIdAndUser(sheetId, name)
                .map(r -> {
                    r.setRole(role);
                    return r;
                })
                .orElseGet(() -> new SheetRole(sheetId, name, role));
        held = roles.saveAndFlush(held);
        audit.recordOnCommit("ROLE_SET sheet=" + sheetId + " by=" + by.strip()
                + " user=" + name + " role=" + role.code());
        return held;
    }

    /**
     * The role a name holds on the sheet: clerk unless it has been given another, and steward while
     * a delegation to it covers the sheet's today.
     */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        Role held = heldRoleOf(sheetId, user);
        if (held != Role.STEWARD && delegatorOf(sheetId, user) != null) {
            return Role.STEWARD;
        }
        return held;
    }

    /** The role a name has been given on the sheet (clerk when none), leaving delegations aside. */
    @Transactional(readOnly = true)
    public Role heldRoleOf(String sheetId, String user) {
        return roles.findBySheetIdAndUser(sheetId, user.strip()).map(SheetRole::getRole).orElse(Role.CLERK);
    }

    /**
     * The steward a name acts for on the sheet today: the delegator of the latest delegation to it
     * that covers the sheet's today, or null when none does or the name is itself a steward.
     */
    @Transactional(readOnly = true)
    public String delegatorOf(String sheetId, String user) {
        String name = user.strip();
        List<Delegation> given = delegations.findBySheetIdAndUserOrderByIdAsc(sheetId, name);
        if (given.isEmpty() || heldRoleOf(sheetId, name) == Role.STEWARD) {
            return null;
        }
        LocalDate today;
        try {
            today = sheets.today(sheetId);
        } catch (SheetNotFoundException e) {
            return null;
        }
        String delegator = null;
        for (Delegation d : given) {
            if (d.covers(today)) {
                delegator = d.getDelegator();
            }
        }
        return delegator;
    }

    @Transactional(readOnly = true)
    public List<Delegation> delegations(String sheetId) {
        sheets.get(sheetId);
        return delegations.findBySheetIdOrderByIdAsc(sheetId);
    }

    /**
     * A steward delegates the steward role to a user from the from-date to the to-date, inclusive
     * (either blank: the sheet's today). Refused (403) to anyone not given the steward role
     * themselves, and (400) for a to-date before the from-date.
     */
    @Transactional
    public Delegation delegate(String sheetId, String by, String user, LocalDate from, LocalDate to) {
        sheets.lock(sheetId);
        sheets.requireNotArchived(sheetId);
        String delegator = by.strip();
        if (heldRoleOf(sheetId, delegator) != Role.STEWARD) {
            throw new PermissionDeniedException(delegator + " is not a steward: only a steward may delegate");
        }
        LocalDate today = sheets.today(sheetId);
        LocalDate start = from == null ? today : from;
        LocalDate end = to == null ? today : to;
        if (end.isBefore(start)) {
            throw new BadDelegationException("A delegation's to-date must be on or after its from-date");
        }
        String name = user.strip();
        Delegation d = delegations.saveAndFlush(new Delegation(sheetId, name, delegator, start, end));
        audit.recordOnCommit("DELEGATED sheet=" + sheetId + " by=" + delegator
                + " user=" + name + " from=" + start + " to=" + end);
        return d;
    }

    /**
     * Refuses (403) an action the sheet's permission matrix does not allow the user's role to take
     * (a blank entry: the standing rule).
     */
    @Transactional(readOnly = true)
    public void requireAllowed(String sheetId, String user, String action) {
        Role role = roleOf(sheetId, user);
        // A restricted user is a clerk in every rule: only their people list is narrowed.
        Role rule = role == Role.RESTRICTED ? Role.CLERK : role;
        if (!sheets.get(sheetId).allows(action, rule.code())) {
            throw new PermissionDeniedException("A " + role.code() + " may not " + action + " on sheet " + sheetId);
        }
    }

    /** Whether the name is a viewer on the sheet: one who may change nothing. */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheetId, String user) {
        return user != null && roleOf(sheetId, user) == Role.VIEWER;
    }

    /**
     * Refuses any change by a viewer (403: a viewer sees every screen and may change nothing), and
     * any change at all to an archived sheet (409).
     */
    @Transactional(readOnly = true)
    public void requireEditor(String sheetId, String user) {
        if (isViewer(sheetId, user)) {
            throw new PermissionDeniedException("A viewer may not change sheet " + sheetId);
        }
        sheets.requireNotArchived(sheetId);
    }

    /** Whether the user may change nothing on the sheet: a viewer, or anyone on an archived sheet. */
    @Transactional(readOnly = true)
    public boolean isReadOnlyFor(String sheetId, String user) {
        return isViewer(sheetId, user) || sheets.get(sheetId).isArchived();
    }

    /**
     * A steward archives the sheet: it stays visible and refuses every change from then on. Refused
     * (403) to anyone but a steward, and (409) when the sheet is already archived.
     */
    @Transactional
    public void archive(String sheetId, String by) {
        sheets.lock(sheetId);
        String name = by.strip();
        if (roleOf(sheetId, name) != Role.STEWARD) {
            throw new PermissionDeniedException(name + " is not a steward: only a steward may archive the sheet");
        }
        sheets.requireNotArchived(sheetId);
        sheets.get(sheetId).archive();
        audit.recordOnCommit("SHEET_ARCHIVED sheet=" + sheetId + " by=" + name);
    }
}
