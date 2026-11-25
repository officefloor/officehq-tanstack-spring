package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** One of a person's past retirements: from its from-date to the day they were unretired. */
@Embeddable
public class Retirement {

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "to_date", nullable = false)
    private LocalDate to;

    protected Retirement() {}

    public Retirement(LocalDate from, LocalDate to) {
        this.from = from;
        this.to = to;
    }

    public LocalDate getFrom() { return from; }

    public LocalDate getTo() { return to; }

    /** Whether {@code date} is after its from-date and before its to-date: no claim may be dated then. */
    public boolean bars(LocalDate date) {
        return date != null && date.isAfter(from) && date.isBefore(to);
    }
}
