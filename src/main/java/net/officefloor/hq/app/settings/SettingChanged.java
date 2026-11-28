package net.officefloor.hq.app.settings;

import net.officefloor.hq.app.audit.SheetChange;

/** A sheet setting saved (its key and value, blank when cleared), or a role assigned to a user name. */
public record SettingChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    /** A setting saved; {@code from} is the from-date given for a dated setting (null: none given, no field). */
    static SettingChanged setting(String user, String sheetId, String key, String value, java.time.LocalDate from) {
        return new SettingChanged("SETTING_CHANGED", sheetId, user,
                "key=" + key + " value=" + (value == null ? "" : value) + (from == null ? "" : " from=" + from));
    }

    static SettingChanged role(String user, UserRole r) {
        return new SettingChanged("ROLE_SET", r.getSheetId(), user,
                "user=" + r.getUserName() + " role=" + r.getRole().label());
    }

    static SettingChanged delegated(String user, Delegation d) {
        return new SettingChanged("DELEGATED", d.getSheetId(), user,
                "user=" + d.getUserName() + " from=" + d.getFromDate() + " to=" + d.getToDate());
    }
}
