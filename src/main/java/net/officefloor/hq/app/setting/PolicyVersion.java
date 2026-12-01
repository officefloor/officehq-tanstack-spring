package net.officefloor.hq.app.setting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;

/** One version of a sheet's policy: the change to one policy setting that made it, numbered from 1 in
 *  the order made, with the setting's from-date (null: none, it counts on every date). */
@Entity
@Table(name = "policy_version")
@IdClass(PolicyVersion.Key.class)
public class PolicyVersion {

    public record Key(String sheetId, Integer number) implements Serializable {
        public Key() {
            this(null, null);
        }
    }

    @Id
    @Column(name = "sheet_id")
    private String sheetId;

    @Id
    @Column(name = "version_no")
    private Integer number;

    @Column(name = "setting_key")
    private String key;

    @Column(name = "from_date")
    private LocalDate from;

    /** The value as text; null when blank. */
    @Column(name = "setting_value")
    private String value;

    protected PolicyVersion() {
    }

    public PolicyVersion(String sheetId, int number, String key, LocalDate from, String value) {
        this.sheetId = sheetId;
        this.number = number;
        this.key = key;
        this.from = from;
        this.value = value;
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

    public LocalDate getFrom() {
        return from;
    }

    public String getValue() {
        return value;
    }

    /** Whether the version is in force on the date: it has no from-date, or one on or before it. */
    public boolean countsOn(LocalDate date) {
        return from == null || (date != null && !from.isAfter(date));
    }
}
