package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/**
 * A policy version: one change to a policy setting (the rounding mode, the floor, the cap, the
 * terms, the late percent or the clerk limit), recorded from a from-date (null: counts always). Its
 * value it set the setting to is kept with it. Its number is its place in the sheet's list, from 1, in the order made.
 */
@Embeddable
public class PolicyVersion {

    @Column(name = "setting_key", nullable = false)
    private String key;

    @Column(name = "from_date")
    private LocalDate from;

    @Column(name = "setting_value")
    private String value;

    protected PolicyVersion() {
    }

    public PolicyVersion(String key, LocalDate from, String value) {
        this.key = key;
        this.from = from;
        this.value = value;
    }

    public String getKey() {
        return key;
    }

    /** The value the version set its setting to; null when not known. */
    public String getValue() {
        return value;
    }

    public LocalDate getFrom() {
        return from;
    }

    /** Whether the version is in force on a date: it has no from-date, or one on or before the date. */
    public boolean countsOn(LocalDate date) {
        return from == null || (date != null && !from.isAfter(date));
    }
}
