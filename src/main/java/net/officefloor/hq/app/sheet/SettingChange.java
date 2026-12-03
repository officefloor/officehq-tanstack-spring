package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * One dated setting recorded, as it was recorded: the key, its from-date, the value (null: blank),
 * and the sheet's today when it was recorded (null: before this was kept; it counts on every date).
 */
@Entity
@Table(name = "setting_change")
public class SettingChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "setting_key", nullable = false)
    private String key;

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "setting_value")
    private String value;

    @Column(name = "made_on")
    private LocalDate madeOn;

    protected SettingChange() {
    }

    public SettingChange(String sheetId, String key, LocalDate from, String value, LocalDate madeOn) {
        this.sheetId = sheetId;
        this.key = key;
        this.from = from;
        this.value = value;
        this.madeOn = madeOn;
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

    /** Whether it was recorded while the sheet's today was on or before {@code day}. */
    public boolean madeBy(LocalDate day) {
        return madeOn == null || !madeOn.isAfter(day);
    }
}
