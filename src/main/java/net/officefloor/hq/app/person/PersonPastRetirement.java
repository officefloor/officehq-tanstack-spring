package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** A retirement that has ended: from the date the person was retired from to the day they were
 *  unretired. A claim dated strictly between the two is refused. */
@Embeddable
public class PersonPastRetirement {

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "to_date", nullable = false)
    private LocalDate toDate;

    protected PersonPastRetirement() {
    }

    public PersonPastRetirement(LocalDate fromDate, LocalDate toDate) {
        this.fromDate = fromDate;
        this.toDate = toDate;
    }

    public LocalDate getFromDate() {
        return fromDate;
    }

    public LocalDate getToDate() {
        return toDate;
    }

    /** Whether a claim dated {@code day} falls after the from-date and before the to-date. */
    public boolean refuses(LocalDate day) {
        return day != null && day.isAfter(fromDate) && day.isBefore(toDate);
    }
}
