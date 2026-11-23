package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * A sheet's policy versions: the policy settings (the rounding mode, the floor, the cap, the terms,
 * the late percent and the clerk limit) are versioned together, every change to one of them being a
 * new version, numbered from 1 in the order made. Each version holds the from-date of its change
 * (null: none, it counts on every date).
 */
public record PolicyVersions(List<Version> versions) {

    /** One version: the change that made it (the setting's key, its value, null for blank) and its from-date. */
    public record Version(LocalDate from, String key, String value) {
    }

    /** The keys of the settings a policy version is made of. */
    public static final Set<String> KEYS = Set.of(DatedSettings.ROUNDING, DatedSettings.FLOOR, DatedSettings.CAP,
            DatedSettings.TERMS, DatedSettings.LATE_PCT, DatedSettings.CLERK_LIMIT);

    public PolicyVersions {
        versions = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(versions));
    }

    /** The from-dates of the versions, in the order made. */
    public List<LocalDate> froms() {
        return versions.stream().map(Version::from).toList();
    }

    /** The current version number: how many versions have been made (0: none). */
    public int current() {
        return versions.size();
    }

    /** The version in force on the date: how many versions have a from-date on or before it (or none). */
    public int on(LocalDate date) {
        int n = 0;
        for (LocalDate from : froms()) {
            if (from == null || date == null || !from.isAfter(date)) {
                n++;
            }
        }
        return n;
    }
}
