package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * One recorded value of a dated setting on a sheet (the floor, the late percent, the sheet's or a
 * grade's terms, the clerk limit, the cap): in force from its from-date until the next one's.
 */
@Entity
@Table(name = "sheet_setting")
public class SheetSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "setting_key", nullable = false)
    private String key;

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    /** The value as saved (plain text); none: the setting allows none and has none from here. */
    @Column(name = "setting_value")
    private String value;

    protected SheetSetting() {
    }

    public SheetSetting(String sheetId, String key, LocalDate from) {
        this.sheetId = sheetId;
        this.key = key;
        this.from = from;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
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

    public void setValue(String value) {
        this.value = value;
    }
}
