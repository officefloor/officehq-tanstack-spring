package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * One value recorded for a dated setting of a sheet (the clerk limit, the floor, the terms, a grade's
 * terms, the late percent, the cap): it holds from its from-date until the next value's from-date.
 * A null value is a recorded blank (no clerk limit, no cap).
 */
@Entity
@Table(name = "dated_setting")
public class DatedSetting {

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

    protected DatedSetting() {
    }

    public DatedSetting(String sheetId, String key, LocalDate from, String value) {
        this.sheetId = sheetId;
        this.key = key;
        this.from = from;
        this.value = value;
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
