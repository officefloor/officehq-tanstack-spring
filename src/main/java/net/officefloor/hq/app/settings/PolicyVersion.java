package net.officefloor.hq.app.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;

/** One version of a sheet's policy: made by a change to one of the policy settings ({@link Setting#isPolicy}),
 *  numbered from 1 in the order made, in force from its from-date (null: none — it counts on every date). */
@Entity
@Table(name = "policy_version")
@IdClass(PolicyVersion.Key.class)
public class PolicyVersion {

    public record Key(String sheetId, int number) implements Serializable {
        public Key() { this(null, 0); }
    }

    @Id
    @Column(name = "sheet_id")
    private String sheetId;

    @Id
    @Column(name = "number")
    private int number;

    @Column(name = "setting_key")
    private String key;

    @Column(name = "from_date")
    private LocalDate fromDate;

    /** The value the change set (null: blank). */
    @Column(name = "setting_value")
    private String value;

    protected PolicyVersion() {}

    public PolicyVersion(String sheetId, int number, String key, LocalDate fromDate, String value) {
        this.sheetId = sheetId;
        this.number = number;
        this.key = key;
        this.fromDate = fromDate;
        this.value = value;
    }

    public String getSheetId() { return sheetId; }
    public int getNumber() { return number; }
    public String getKey() { return key; }
    public LocalDate getFromDate() { return fromDate; }
    public String getValue() { return value; }

    /** Whether the version counts on {@code date}: it has no from-date, or its from-date is on or before it. */
    public boolean countsOn(LocalDate date) {
        return fromDate == null || !fromDate.isAfter(date);
    }
}
