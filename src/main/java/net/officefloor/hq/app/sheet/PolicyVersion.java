package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * One version of the sheet's policy: a change to one of the policy settings (the rounding mode, the
 * floor, the cap, the terms, the late percent, the clerk limit) to a value, numbered from 1 in the order made.
 * It is in force on a date when its from-date is on or before it; one with no from-date always is.
 */
@Entity
@Table(name = "policy_version")
public class PolicyVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "sheet_id", nullable = false)
    private Sheet sheet;

    @Column(name = "number", nullable = false)
    private int number;

    @Column(name = "setting_key", nullable = false)
    private String key;

    @Column(name = "from_date")
    private LocalDate from;

    /** The value the change set (null: the setting was cleared). */
    @Column(name = "setting_value")
    private String value;

    protected PolicyVersion() {}

    PolicyVersion(Sheet sheet, int number, String key, LocalDate from, String value) {
        this.sheet = sheet;
        this.value = value;
        this.number = number;
        this.key = key;
        this.from = from;
    }

    public int getNumber() { return number; }

    public String getKey() { return key; }

    public LocalDate getFrom() { return from; }

    public String getValue() { return value; }

    /** Whether the version counts on a date: its from-date is on or before it, or it has none. */
    public boolean countsOn(LocalDate date) {
        return from == null || (date != null && !from.isAfter(date));
    }
}
