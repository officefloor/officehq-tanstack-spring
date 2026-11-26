package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** A retirement that has ended: from its from-date to the day the person was unretired. */
@Embeddable
public class PastRetirement {

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "to_date", nullable = false)
    private LocalDate to;

    protected PastRetirement() {
    }

    public PastRetirement(LocalDate from, LocalDate to) {
        this.from = from;
        this.to = to;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    /** Whether the day falls strictly after the from and strictly before the to. */
    public boolean within(LocalDate day) {
        return day != null && day.isAfter(from) && day.isBefore(to);
    }
}
