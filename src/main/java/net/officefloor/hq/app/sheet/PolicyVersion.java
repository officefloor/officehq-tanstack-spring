package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import net.officefloor.hq.app.history.HistoryListener;

/** One version of a sheet's policy: made by a change to one of its policy settings (see
 *  {@link Sheet#POLICY_KEYS}), numbered from 1 in the order made, in force from its from-date (a
 *  null from-date counts always). */
@Entity
@EntityListeners(HistoryListener.class)
@Table(name = "policy_version")
public class PolicyVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "version_no", nullable = false)
    private int number;

    @Column(name = "setting_key", nullable = false)
    private String key;

    @Column(name = "from_date")
    private LocalDate from;

    /** The value the change set, as shown (blank: none); null when not recorded. */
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

    public Long getId() {
        return id;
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

    /** Whether the version is in force on a day: its from-date is on or before it, or it has none. */
    public boolean inForceOn(LocalDate day) {
        return from == null || (day != null && !from.isAfter(day));
    }
}
