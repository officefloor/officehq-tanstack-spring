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

    protected PersonHold() {
    }

    public PersonHold(LocalDate from, LocalDate to) {
        this.from = from;
        this.to = to;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    /** Whether the hold covers the date. */
    public boolean covers(LocalDate date) {
        return !date.isBefore(from) && (to == null || !date.isAfter(to));
    }
}
