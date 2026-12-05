package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/**
 * A policy version: one change to a policy setting (the rounding mode, the floor, the cap, the
 * terms, the late percent or the clerk limit), recorded from a from-date (null: counts always). Its
 * number is its place in the sheet's list, from 1, in the order made.
 */
@Embeddable
public class PolicyVersion {

    @Column(name = "setting_key", nullable = false)
    private String key;

    @Column(name = "from_date")
    private LocalDate from;

    protected PolicyVersion() {
    }

    public PolicyVersion(String key, LocalDate from) {
        this.key = key;
        this.from = from;
    }

    public String getKey() {
        return key;
    }

    public LocalDate getFrom() {
        return from;
    }

    /** Whether the version is in force on a date: it has no from-date, or one on or before the date. */
    public boolean countsOn(LocalDate date) {
        return from == null || (date != null && !from.isAfter(date));
    }
}
