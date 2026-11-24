package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** One dated value of a sheet's setting: the value of {@code key} from {@code fromDate} on, until the
 *  next later from-date of the same key. A null value means none (no clerk limit, no cap). */
@Embeddable
public class SheetSetting {

    @Column(name = "setting_key", nullable = false)
    private String key;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "setting_value")
    private String value;

    protected SheetSetting() {}

    public SheetSetting(String key, LocalDate fromDate, String value) {
        this.key = key;
        this.fromDate = fromDate;
        this.value = value;
    }

    public String getKey() { return key; }

    public LocalDate getFromDate() { return fromDate; }

    public String getValue() { return value; }
}
