package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** A person's own terms recorded from a date: the days, or null for none from that date. */
@Embeddable
public class PersonTerms {

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    /** The terms in days; null: none of the person's own from the date. */
    @Column(name = "terms")
    private Integer terms;

    protected PersonTerms() {
    }

    public PersonTerms(LocalDate from, Integer terms) {
        this.from = from;
        this.terms = terms;
    }

    public LocalDate getFrom() {
        return from;
    }

    public Integer getTerms() {
        return terms;
    }
}
