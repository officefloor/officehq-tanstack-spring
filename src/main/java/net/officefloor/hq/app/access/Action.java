package net.officefloor.hq.app.access;

import java.util.EnumSet;
import java.util.Set;

/** An action the permission matrix governs, with the roles that may take it by the standing rule. */
public enum Action {
    open(EnumSet.of(Role.clerk, Role.steward, Role.restricted)),
    settle(EnumSet.of(Role.clerk, Role.steward, Role.restricted)),
    void_("void", EnumSet.of(Role.clerk, Role.steward, Role.restricted)),
    reassign(EnumSet.of(Role.steward)),
    close(EnumSet.of(Role.clerk, Role.steward, Role.restricted)),
    reopen(EnumSet.of(Role.steward)),
    /** Change the sheet's today: anyone but a viewer by the standing rule. */
    today(EnumSet.of(Role.clerk, Role.steward, Role.restricted));

    private final String key;
    private final Set<Role> standing;

    Action(Set<Role> standing) {
        this(null, standing);
    }

    Action(String key, Set<Role> standing) {
        this.key = key;
        this.standing = standing;
    }

    /** The action's name in the matrix (the setting key is perm-<key>). */
    public String key() {
        return key != null ? key : name();
    }

    /** The roles that may take it when its matrix entry is blank. */
    public Set<Role> standing() {
        return standing;
    }

    /** The action by its key, or null. */
    public static Action of(String key) {
        for (Action a : values()) {
            if (a.key().equals(key)) {
                return a;
            }
        }
        return null;
    }
}
