package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A person's own terms recorded from a from-date (terms null: none from then on). */
@Entity
@Table(name = "person_terms")
public class PersonTerms {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "terms")
    private Integer terms;

    protected PersonTerms() {
    }

    PersonTerms(LocalDate from, Integer terms) {
        this.from = from;
        this.terms = terms;
    }

    public LocalDate getFrom() {
        return from;
    }

    public Integer getTerms() {
        return terms;
    }

    /** True when it applies on {@code date}: its from-date is on or before it. */
    public boolean appliesOn(LocalDate date) {
        return !from.isAfter(date);
    }
}
