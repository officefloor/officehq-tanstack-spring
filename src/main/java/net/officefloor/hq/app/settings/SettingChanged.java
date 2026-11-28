package net.officefloor.hq.app.settings;

import net.officefloor.hq.app.audit.SheetChange;

/** A sheet setting saved (its key and value, blank when cleared), or a role assigned to a user name. */
public record SettingChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static SettingChanged setting(String user, Setting s) {
        return new SettingChanged("SETTING_CHANGED", s.getSheetId(), user,
                "key=" + s.getKey() + " value=" + (s.getValue() == null ? "" : s.getValue()));
    }

    static SettingChanged role(String user, UserRole r) {
        return new SettingChanged("ROLE_SET", r.getSheetId(), user,
                "user=" + r.getUserName() + " role=" + r.getRole().label());
    }
}
