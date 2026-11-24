package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A hold on a person, from its from-date to its to-date (both inclusive; no to-date: open-ended). */
@Entity
@Table(name = "person_hold")
public class PersonHold {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "to_date")
    private LocalDate toDate;

    /** The sheet's today when the hold was added; null: counts on every date. */
    @Column(name = "recorded_on")
    private LocalDate recordedOn;

    protected PersonHold() {}

    PersonHold(LocalDate fromDate, LocalDate toDate, LocalDate recordedOn) {
        this.fromDate = fromDate;
        this.toDate = toDate;
        this.recordedOn = recordedOn;
    }

    /** Whether the hold had been added by the end of the date. */
    public boolean recordedBy(LocalDate date) { return recordedOn == null || !recordedOn.isAfter(date); }

    public Long getId() { return id; }

    public LocalDate getFromDate() { return fromDate; }

    /** The last date the hold covers; null: it has no end. */
    public LocalDate getToDate() { return toDate; }

    /** Whether the hold covers the date. */
    public boolean covers(LocalDate date) {
        return !date.isBefore(fromDate) && (toDate == null || !date.isAfter(toDate));
    }
}
