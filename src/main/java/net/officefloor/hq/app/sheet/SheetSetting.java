package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One recorded value of a dated setting (the floor, the late percent, the sheet's or a grade's
 * terms, the clerk limit, the cap): in force from its from-date until the key's next later from-date.
 * A null value records "none" (no clerk limit, no cap, a grade on the sheet's terms).
 */
@Entity
@Table(name = "sheet_setting")
public class SheetSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "sheet_id", nullable = false, updatable = false)
    private Sheet sheet;

    @Column(name = "setting_key", nullable = false, updatable = false)
    private String key;

    @Column(name = "from_date", nullable = false, updatable = false)
    private LocalDate fromDate;

    @Column(name = "setting_value", precision = 14, scale = 2)
    private BigDecimal value;

    protected SheetSetting() {
    }

    SheetSetting(Sheet sheet, String key, LocalDate fromDate, BigDecimal value) {
        this.sheet = sheet;
        this.key = key;
        this.fromDate = fromDate;
        this.value = value;
    }

    public String getKey() {
        return key;
    }

    public LocalDate getFromDate() {
        return fromDate;
    }

    public BigDecimal getValue() {
        return value;
    }

    void setValue(BigDecimal value) {
        this.value = value;
    }
}
