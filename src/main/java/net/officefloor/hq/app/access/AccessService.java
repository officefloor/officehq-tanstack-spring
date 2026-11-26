package net.officefloor.hq.app.access;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's roles and settings: its clerk limit, which with the roles decides who may settle what, and its floor. */
@Service
public class AccessService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;
    private final DelegationRepository delegations;

    public AccessService(SheetRoleRepository roles, SheetService sheets, EntityManager entityManager,
            ApplicationEventPublisher events, RollupService rollup, DelegationRepository delegations) {
        this.rollup = rollup;
        this.delegations = delegations;
        this.roles = roles;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<SheetRole> roles(String sheetId) {
        sheets.get(sheetId);
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /**
     * The role the user acts in on the sheet: a steward while a delegation to them is in force on the
     * sheet's today, else the role given them (clerk unless given another).
     */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        Role given = givenRoleOf(sheetId, user);
        if (given != Role.steward && delegation(sheetId, user) != null) {
            return Role.steward;
        }
        return given;
    }

    /** The role given the user on the sheet, ignoring delegations: clerk unless given another. */
    @Transactional(readOnly = true)
    public Role givenRoleOf(String sheetId, String user) {
        return roles.findById(new SheetRole.Key(sheetId, user.strip())).map(SheetRole::getRole).orElse(Role.clerk);
    }

    /** The sheet's delegations, in the order they were made. */
    @Transactional(readOnly = true)
    public List<Delegation> delegations(String sheetId) {
        sheets.get(sheetId);
        return delegations.findBySheetIdOrderByIdAsc(sheetId);
    }

    /**
     * The delegation in force for the user on the sheet's today (the latest made, when more than one
     * is), or null when none is or the sheet does not exist.
     */
    @Transactional(readOnly = true)
    public Delegation delegation(String sheetId, String user) {
        if (sheetId == null || user == null) {
            return null;
        }
        LocalDate today;
        try {
            today = sheets.today(sheetId);
        } catch (ResponseStatusException noSheet) {
            return null;
        }
        return delegations.findBySheetIdAndUserNameOrderByIdDesc(sheetId, user.strip()).stream()
                .filter(d -> d.covers(today)).findFirst().orElse(null);
    }

    /**
     * The steward the user acts for on the sheet's today: who delegated the steward role to them,
     * while they are not a steward themselves; null otherwise.
     */
    @Transactional(readOnly = true)
    public String actingFor(String sheetId, String user) {
        if (user == null || givenRoleOf(sheetId, user) == Role.steward) {
            return null;
        }
        Delegation d = delegation(sheetId, user);
        return d == null ? null : d.getDelegatedBy();
    }

    /**
     * Delegate the steward role to {@code name} from {@code from} to {@code to} (inclusive; a blank
     * date is the sheet's today). Refused unless {@code user} is given the steward role, or when the
     * to-date is before the from-date.
     */
    @Transactional
    public Delegation delegate(String sheetId, String name, LocalDate from, LocalDate to, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        String by = user.strip();
        if (givenRoleOf(sheetId, by) != Role.steward) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can delegate the steward role");
        }
        LocalDate f = from != null ? from : sheet.getToday();
        LocalDate t = to != null ? to : sheet.getToday();
        if (t.isBefore(f)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The to-date is before the from-date");
        }
        Delegation saved = delegations.saveAndFlush(new Delegation(sheetId, name.strip(), by, f, t));
        events.publishEvent(new AuditEvent("DELEGATED", sheetId, by,
                "user=" + saved.getUserName(), "from=" + f, "to=" + t));
        return saved;
    }

    /** Give a user name a role on the sheet; refused for an unknown role. */
    @Transactional
    public SheetRole setRole(String sheetId, String name, String roleName, String user) {
        Role role = Role.parse(roleName == null ? null : roleName.strip());
        if (role == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such role");
        }
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        String who = name.strip();
        SheetRole r = roles.findById(new SheetRole.Key(sheetId, who)).orElseGet(() -> new SheetRole(sheetId, who, role));
        r.setRole(role);
        SheetRole saved = roles.saveAndFlush(r);
        events.publishEvent(new AuditEvent("ROLE_SET", sheetId, user.strip(),
                "user=" + saved.getUserName(), "role=" + saved.getRole().name()));
        return saved;
    }

    /** The sheet's clerk limit in force on its today, or null for none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return sheets.get(sheetId).getClerkLimit();
    }

    /** The sheet with its settings. */
    @Transactional(readOnly = true)
    public Sheet settings(String sheetId) {
        return sheets.get(sheetId);
    }

    /**
     * One dated setting the form sent: its key, its value (null: none — no clerk limit, no cap, a
     * grade on the sheet's terms) and its from-date (null: the sheet's today, and the audit line
     * names no from-date). {@code text} is the value as the audit line shows it.
     */
    public record DatedSetting(String key, BigDecimal value, String text, LocalDate from) {
    }

    /** One permission-matrix entry the form sent: the action and its roles, normalised ("" for the standing rule). */
    public record Permission(String action, String roles) {
    }

    /** The roles that may take each action when the matrix leaves it blank. */
    private static final java.util.Map<String, java.util.Set<Role>> STANDING = java.util.Map.of(
            "open", java.util.Set.of(Role.clerk, Role.steward),
            "settle", java.util.Set.of(Role.clerk, Role.steward),
            "void", java.util.Set.of(Role.clerk, Role.steward),
            "close", java.util.Set.of(Role.clerk, Role.steward),
            "reassign", java.util.Set.of(Role.steward),
            "reopen", java.util.Set.of(Role.steward));

    /**
     * A permission entry as typed, normalised: its roles trimmed and joined by commas, without repeats;
     * "" when blank. Null when it names a role that does not exist (or an empty one).
     */
    public static String normaliseRoles(String typed) {
        if (typed == null || typed.isBlank()) {
            return "";
        }
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String part : typed.split(",", -1)) {
            Role r = Role.parse(part.strip());
            if (r == null) {
                return null;
            }
            out.add(r.name());
        }
        return String.join(",", out);
    }

    /** The roles that may take the action on the sheet: those the matrix sets, else the standing rule. */
    public static java.util.Set<Role> allowed(Sheet sheet, String action) {
        String set = sheet.getPermission(action);
        if (set == null || set.isBlank()) {
            return STANDING.get(action);
        }
        java.util.Set<Role> out = java.util.EnumSet.noneOf(Role.class);
        for (String part : set.split(",")) {
            Role r = Role.parse(part.strip());
            if (r != null) {
                out.add(r);
            }
        }
        return out;
    }

    /** Whether the user's role may take the action on the sheet. */
    @Transactional(readOnly = true)
    public boolean may(String sheetId, String user, String action) {
        return allowed(sheets.get(sheetId), action).contains(roleOf(sheetId, user));
    }

    /** Whether the user is a viewer on the sheet, who may change nothing. */
    @Transactional(readOnly = true)
    public boolean isViewer(String sheetId, String user) {
        return user != null && roleOf(sheetId, user) == Role.viewer;
    }

    /** Whether the sheet is archived, so every change to it is refused. */
    @Transactional(readOnly = true)
    public boolean isArchived(String sheetId) {
        return sheetId != null && sheets.isArchived(sheetId);
    }

    /** Refuse (403) any change to an archived sheet, and any change asked for by a viewer on the sheet. */
    @Transactional(readOnly = true)
    public void requireEditor(String sheetId, String user) {
        if (isArchived(sheetId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The sheet is archived: nothing on it may change");
        }
        if (isViewer(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "A viewer may change nothing here");
        }
    }

    /** Refuse (403), unless the user's role may take the action on the sheet. */
    @Transactional(readOnly = true)
    public void require(String sheetId, String user, String action) {
        if (!may(sheetId, user, action)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your role may not " + action + " here");
        }
    }

    /**
     * Save the settings the form sent: each dated setting in {@code dated}, in the order given, is
     * recorded from its from-date (a value already recorded from that date is replaced; the values
     * recorded from other dates are kept), then the policy date when {@code setPolicyDate} (null
     * clears it), then the period-numbering-from date when {@code setPeriodNumberingFrom} (null clears
     * it), then the entry date when {@code setEntryDate} (null: off), then the grace days when {@code setGraceDays} (null: off), then the pot when {@code setPot} (null: none). Each change is followed by the rollup lines of the figures it moved.
     */
    @Transactional
    public Sheet saveSettings(String sheetId, List<DatedSetting> dated, boolean setPolicyDate, LocalDate policyDate,
            boolean setPeriodNumberingFrom, LocalDate periodNumberingFrom, boolean setEntryDate, LocalDate entryDate,
            boolean setGraceDays, Integer graceDays, boolean setPot, BigDecimal pot,
            List<Permission> permissions, String user) {
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        for (DatedSetting d : dated) {
            LocalDate from = d.from() != null ? d.from() : sheet.getToday();
            rollup.tracking(sheetId, user, () -> {
                sheet.recordSetting(d.key(), from, d.value());
                entityManager.flush();
                if (d.from() == null) {
                    events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                            "key=" + d.key(), "value=" + d.text()));
                } else {
                    events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                            "key=" + d.key(), "value=" + d.text(), "from=" + d.from()));
                }
                return sheet;
            });
        }
        if (setPolicyDate) {
            // The policy date decides how live figures round (null: the sheet's today).
            rollup.tracking(sheetId, user, () -> {
                sheet.setPolicyDate(policyDate);
                entityManager.flush();
                events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                        "key=policy-date", "value=" + (policyDate == null ? "" : policyDate.toString())));
                return sheet;
            });
        }
        if (setPeriodNumberingFrom) {
            // Decides only how claims opened from now on are numbered: no figure moves.
            sheet.setPeriodNumberingFrom(periodNumberingFrom);
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=period-numbering-from", "value=" + (periodNumberingFrom == null ? "" : periodNumberingFrom.toString())));
        }
        if (setEntryDate) {
            // Decides only the default date of claims added from now on: no figure moves.
            sheet.setEntryDate(entryDate);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=entry-date", "value=" + (entryDate == null ? "" : entryDate.toString())));
        }
        if (setGraceDays) {
            // Decides only which periods close when the sheet's today next changes: no figure moves.
            sheet.setGraceDays(graceDays);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=grace-days", "value=" + (graceDays == null ? "" : graceDays.toString())));
        }
        if (setPot) {
            // Decides only the pools' cuts, worked out as they are shown: no figure moves.
            sheet.setPot(pot);
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=pot", "value=" + (pot == null ? "" : pot.toPlainString())));
        }
        for (Permission p : permissions) {
            // Decides only who may take an action from now on: no figure moves.
            sheet.setPermission(p.action(), p.roles());
            entityManager.flush();
            events.publishEvent(new AuditEvent("SETTING_CHANGED", sheetId, user.strip(),
                    "key=perm-" + p.action(), "value=" + p.roles()));
        }
        return sheet;
    }

    /**
     * Whether the user may settle outright a claim of this due: a due of n/a (null) is within any
     * limit, and a steward settles anything; a clerk's settle of a claim above the sheet's clerk
     * limit instead sends it for a steward's approval. Runs in the caller's transaction.
     */
    @Transactional(readOnly = true)
    public boolean maySettle(String sheetId, String user, BigDecimal due) {
        BigDecimal limit = clerkLimit(sheetId);
        if (due == null || limit == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return roleOf(sheetId, user) == Role.steward;
    }

    /** Whether the user is a steward on the sheet. */
    @Transactional(readOnly = true)
    public boolean isSteward(String sheetId, String user) {
        return roleOf(sheetId, user) == Role.steward;
    }

    /** Refuse, unless the user is a steward on the sheet (who approves or rejects a PENDING claim). */
    @Transactional(readOnly = true)
    public void requireSteward(String sheetId, String user) {
        requireSteward(sheetId, user, "Only a steward can approve or reject a claim");
    }

    /** Refuse (403) with the reason given, unless the user is a steward on the sheet. */
    @Transactional(readOnly = true)
    public void requireSteward(String sheetId, String user, String reason) {
        if (roleOf(sheetId, user) != Role.steward) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, reason);
        }
    }
}
