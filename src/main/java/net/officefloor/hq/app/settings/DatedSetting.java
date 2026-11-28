package net.officefloor.hq.app.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;

/** One recorded value of a dated setting: its value (null: blank) in force from its from-date until the key's next one. */
@Entity
@Table(name = "sheet_setting_dated")
@IdClass(DatedSetting.Key.class)
public class DatedSetting {

    public record Key(String sheetId, String key, LocalDate fromDate) implements Serializable {
        public Key() { this(null, null, null); }
    }

    @Id
    @Column(name = "sheet_id")
    private String sheetId;

    @Id
    @Column(name = "setting_key")
    private String key;

    @Id
    @Column(name = "from_date")
    private LocalDate fromDate;

    @Column(name = "setting_value")
    private String value;

    protected DatedSetting() {}

    public DatedSetting(String sheetId, String key, LocalDate fromDate, String value) {
        this.sheetId = sheetId;
        this.key = key;
        this.fromDate = fromDate;
        this.value = value;
    }

    public String getSheetId() { return sheetId; }
    public String getKey() { return key; }
    public LocalDate getFromDate() { return fromDate; }
    public String getValue() { return value; }

    public void setValue(String value) { this.value = value; }
}
