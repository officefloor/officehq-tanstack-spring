package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** A hold on a person: from its from-date to its to-date, both inclusive (no to-date: open-ended). */
@Embeddable
public class Hold {

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "to_date")
    private LocalDate to;

    protected Hold() {
    }

    public Hold(LocalDate from, LocalDate to) {
        this.from = from;
        this.to = to;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    /** Whether the day falls within the hold. */
    public boolean covers(LocalDate day) {
        return day != null && !day.isBefore(from) && (to == null || !day.isAfter(to));
    }
}
