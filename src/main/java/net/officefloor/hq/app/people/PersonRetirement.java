package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * A past retirement of a person, ended by unretiring them: from its from-date to the day it ended
 * (the sheet's today when they were unretired). A claim dated after the from and before the to is
 * refused as a claim after a retirement is.
 */
@Entity
@Table(name = "person_retirement")
public class PersonRetirement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "to_date", nullable = false)
    private LocalDate to;

    /** The sheet's today when the retirement was set; null when not known. */
    @Column(name = "retired_on")
    private LocalDate retiredOn;

    /** The sheet's today when the person was unretired. */
    @Column(name = "unretired_on")
    private LocalDate unretiredOn;

    protected PersonRetirement() {
    }

    PersonRetirement(LocalDate from, LocalDate to, LocalDate retiredOn, LocalDate unretiredOn) {
        this.from = from;
        this.to = to;
        this.retiredOn = retiredOn;
        this.unretiredOn = unretiredOn;
    }

    public Long getId() {
        return id;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    /** True when a claim on {@code date} falls after the from and before the to. */
    public boolean excludes(LocalDate date) {
        return date != null && date.isAfter(from) && date.isBefore(to);
    }

    /**
     * Whether the retirement was in force at the end of {@code day}: set by then, not yet ended,
     * and its from-date reached.
     */
    public boolean reachedAsOf(LocalDate day) {
        return (retiredOn == null || !retiredOn.isAfter(day))
                && (unretiredOn == null || unretiredOn.isAfter(day))
                && !day.isBefore(from);
    }
}
