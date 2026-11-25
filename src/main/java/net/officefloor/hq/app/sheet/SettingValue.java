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
 * One recorded value of a dated setting (the floor, late percent, terms, a grade's terms, the clerk
 * limit, the cap): in force from its from-date until the key's next one. A value of none (null) is a
 * cleared setting (no clerk limit, no cap, a grade on the sheet's terms).
 */
@Entity
@Table(name = "setting_value")
public class SettingValue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "sheet_id", nullable = false)
    private Sheet sheet;

    @Column(name = "setting_key", nullable = false)
    private String key;

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "setting_value")
    private String value;

    protected SettingValue() {}

    SettingValue(Sheet sheet, String key, LocalDate from, String value) {
        this.sheet = sheet;
        this.key = key;
        this.from = from;
        this.value = value;
    }

    public String getKey() { return key; }

    public LocalDate getFrom() { return from; }

    public String getValue() { return value; }

    void setValue(String value) { this.value = value; }
}
