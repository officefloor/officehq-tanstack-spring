package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** A past retirement of a person: retired from a date, and unretired on another. */
@Embeddable
public class PersonRetirement {

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "to_date", nullable = false)
    private LocalDate to;

    protected PersonRetirement() {
    }

    public PersonRetirement(LocalDate from, LocalDate to) {
        this.from = from;
        this.to = to;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    /** Whether the date is strictly after the from-date and strictly before the to-date. */
    public boolean excludes(LocalDate date) {
        return date.isAfter(from) && date.isBefore(to);
    }
}
