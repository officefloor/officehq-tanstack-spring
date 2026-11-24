package net.officefloor.hq.app.role;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** An action the permission matrix governs, with the roles that may take it when the sheet's
 *  entry for it is blank (the standing rule). */
public enum Permission {
    OPEN(EnumSet.of(Role.CLERK, Role.STEWARD, Role.RESTRICTED)),
    SETTLE(EnumSet.of(Role.CLERK, Role.STEWARD, Role.RESTRICTED)),
    VOID(EnumSet.of(Role.CLERK, Role.STEWARD, Role.RESTRICTED)),
    REASSIGN(EnumSet.of(Role.STEWARD)),
    CLOSE(EnumSet.of(Role.CLERK, Role.STEWARD, Role.RESTRICTED)),
    REOPEN(EnumSet.of(Role.STEWARD)),
    /** Change the sheet's today. */
    TODAY(EnumSet.of(Role.CLERK, Role.STEWARD, Role.RESTRICTED));

    private final Set<Role> standing;

    Permission(Set<Role> standing) {
        this.standing = standing;
    }

    /** The roles that may take the action when the sheet's entry is blank. */
    public Set<Role> standing() {
        return standing;
    }

    /** The action as stored and named in setting keys (lower case). */
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The setting key for the action: {@code perm-<action>}. */
    public String key() {
        return "perm-" + code();
    }

    /** The action named by a code, if it is one. */
    public static Optional<Permission> parse(String code) {
        for (Permission p : values()) {
            if (p.code().equals(code)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }
}
