package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** A hold on a person: from a date and, when set, to a date (both inclusive). */
@Embeddable
public class PersonHold {

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    /** The last day the hold covers; null: open-ended. */
    @Column(name = "to_date")
    private LocalDate to;

    /** The sheet's today when the hold was put on; null: from the beginning of time. */
    @Column(name = "set_on")
    private LocalDate setOn;

    protected PersonHold() {
    }

    public PersonHold(LocalDate from, LocalDate to) {
        this(from, to, null);
    }

    public PersonHold(LocalDate from, LocalDate to, LocalDate setOn) {
        this.from = from;
        this.to = to;
        this.setOn = setOn;
    }

    /** Whether the hold was put on while the sheet's today was on or before the date. */
    public boolean putOnBy(LocalDate asOf) {
        return setOn == null || !setOn.isAfter(asOf);
    }

    public LocalDate getFrom() {
        return from;
    }

    /** The sheet's today when the hold was put on; null for one from before it was kept. */
    public LocalDate getSetOn() {
        return setOn;
    }

    public LocalDate getTo() {
        return to;
    }

    /** Whether the hold covers the date. */
    public boolean covers(LocalDate date) {
        return !date.isBefore(from) && (to == null || !date.isAfter(to));
    }
}
