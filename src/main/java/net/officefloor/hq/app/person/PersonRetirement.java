package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** A past retirement of a person: from its from-date to the day they were unretired. */
@Embeddable
public class PersonRetirement {

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    /** The sheet's today when the person was unretired. */
    @Column(name = "to_date", nullable = false)
    private LocalDate to;

    /** The sheet's today when the person was retired; null: from the beginning of time. */
    @Column(name = "retired_on")
    private LocalDate retiredOn;

    protected PersonRetirement() {
    }

    public PersonRetirement(LocalDate from, LocalDate to, LocalDate retiredOn) {
        this.from = from;
        this.to = to;
        this.retiredOn = retiredOn;
    }

    public LocalDate getFrom() {
        return from;
    }

    /** The sheet's today when the retirement was made; null for one from before it was kept. */
    public LocalDate getRetiredOn() {
        return retiredOn;
    }

    public LocalDate getTo() {
        return to;
    }

    /** Whether a claim dated on the day is refused: after the from and before the to. */
    public boolean refuses(LocalDate date) {
        return date.isAfter(from) && date.isBefore(to);
    }

    /**
     * Whether, as the person stood at the end of {@code asOf}, this retirement was in force and its
     * date reached: retired while the sheet's today was on or before it, unretired only after it.
     */
    public boolean retiredAsOf(LocalDate asOf) {
        return !asOf.isBefore(from) && (retiredOn == null || !retiredOn.isAfter(asOf)) && to.isAfter(asOf);
    }
}
