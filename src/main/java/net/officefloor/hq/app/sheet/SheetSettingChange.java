package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** One change of a sheet's dated settings, kept so they can be rebuilt as they stood at the end of a
 *  date: a value recorded for a key and from-date, or every value of a key dropped (forgotten), made
 *  while the sheet's today was {@code recordedOn}. */
@Embeddable
public class SheetSettingChange {

    @Column(name = "setting_key", nullable = false)
    private String key;

    @Column(name = "from_date")
    private LocalDate fromDate;

    @Column(name = "setting_value")
    private String value;

    @Column(name = "forgotten", nullable = false)
    private boolean forgotten;

    @Column(name = "recorded_on", nullable = false)
    private LocalDate recordedOn;

    protected SheetSettingChange() {}

    SheetSettingChange(String key, LocalDate fromDate, String value, boolean forgotten, LocalDate recordedOn) {
        this.key = key;
        this.fromDate = fromDate;
        this.value = value;
        this.forgotten = forgotten;
        this.recordedOn = recordedOn;
    }

    public String getKey() { return key; }

    public LocalDate getFromDate() { return fromDate; }

    public String getValue() { return value; }

    public boolean isForgotten() { return forgotten; }

    public LocalDate getRecordedOn() { return recordedOn; }
}
