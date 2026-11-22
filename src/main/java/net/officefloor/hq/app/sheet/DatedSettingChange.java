package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** One dated setting value recorded, kept in the order recorded with the sheet's today then. */
@Entity
@Table(name = "dated_setting_change")
public class DatedSettingChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "setting_key", nullable = false, length = 30)
    private String key;

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "setting_value", length = 30)
    private String value;

    /** The sheet's today when the value was recorded. */
    @Column(name = "set_on", nullable = false)
    private LocalDate setOn;

    protected DatedSettingChange() {
    }

    public DatedSettingChange(String sheetId, String key, LocalDate from, String value, LocalDate setOn) {
        this.sheetId = sheetId;
        this.key = key;
        this.from = from;
        this.value = value;
        this.setOn = setOn;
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

    public LocalDate getSetOn() {
        return setOn;
    }
}
