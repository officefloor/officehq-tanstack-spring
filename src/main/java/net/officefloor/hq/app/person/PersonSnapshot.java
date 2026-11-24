package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A snapshot line of a person: the day being left when the sheet's today changed, and their
 *  due-total as it stood then (null: n/a), as the SNAPSHOT audit line wrote it. */
@Entity
@Table(name = "person_snapshot")
public class PersonSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "day_left")
    private LocalDate dayLeft;

    @Column(name = "due_total", precision = 19, scale = 2)
    private BigDecimal dueTotal;

    protected PersonSnapshot() {}

    PersonSnapshot(LocalDate dayLeft, BigDecimal dueTotal) {
        this.dayLeft = dayLeft;
        this.dueTotal = dueTotal;
    }

    public Long getId() { return id; }

    /** The day being left; null when the sheet had no today yet. */
    public LocalDate getDayLeft() { return dayLeft; }

    /** The due-total then; null: n/a. */
    public BigDecimal getDueTotal() { return dueTotal; }
}
