package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * One policy version of a sheet: made by a change to one of its policy settings (see
 * {@link Sheet#POLICY_KEYS}), numbered from 1 in the order made. It is in force on a date when its
 * from-date is on or before it; one with no from-date is in force always.
 */
@Entity
@Table(name = "policy_version")
public class PolicyVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false, updatable = false)
    private String sheetId;

    @Column(name = "version_no", nullable = false, updatable = false)
    private int number;

    @Column(name = "setting_key", nullable = false, updatable = false)
    private String key;

    @Column(name = "from_date", updatable = false)
    private LocalDate fromDate;

    /** The value the setting was given, as shown; null for a version made before values were kept. */
    @Column(name = "setting_value", updatable = false)
    private String value;

    protected PolicyVersion() {
    }

    public PolicyVersion(String sheetId, int number, String key, LocalDate fromDate, String value) {
        this.sheetId = sheetId;
        this.number = number;
        this.key = key;
        this.fromDate = fromDate;
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public String getSheetId() {
        return sheetId;
    }

    public int getNumber() {
        return number;
    }

    public String getKey() {
        return key;
    }

    public LocalDate getFromDate() {
        return fromDate;
    }

    /** Whether the version is in force on the date: no from-date, or one on or before it. */
    public boolean inForceOn(LocalDate date) {
        return fromDate == null || !fromDate.isAfter(date);
    }
}
