package net.officefloor.hq.app.access;

import java.util.EnumSet;
import java.util.Set;

/**
 * An action governed by the sheet's permission matrix, with its standing rule: the roles that may
 * take it while its entry is blank.
 */
public enum Action {
    open(EnumSet.of(Role.clerk, Role.steward)),
    settle(EnumSet.of(Role.clerk, Role.steward)),
    void_(EnumSet.of(Role.clerk, Role.steward)),
    reassign(EnumSet.of(Role.steward)),
    close(EnumSet.of(Role.clerk, Role.steward)),
    reopen(EnumSet.of(Role.steward)),
    /** Changing the sheet's today: anyone but a viewer under the standing rule. */
    today(EnumSet.of(Role.clerk, Role.steward));

    private final Set<Role> standing;

    Action(Set<Role> standing) {
        this.standing = standing;
    }

    /** The action's name as keyed in settings (perm-<key>). */
    public String key() {
        return this == void_ ? "void" : name();
    }

    /** The roles that may take it under the standing rule. */
    public Set<Role> standing() {
        return standing;
    }

    /** The action of a key (open, settle, void, reassign, close, reopen, today); null when none. */
    public static Action ofKey(String key) {
        for (Action a : values()) {
            if (a.key().equals(key)) {
                return a;
            }
        }
        return null;
    }
}
