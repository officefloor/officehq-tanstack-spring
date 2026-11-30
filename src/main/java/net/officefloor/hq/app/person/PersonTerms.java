package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** A person's own terms in days held from a date; null terms: none from then (their grade's, else the sheet's, apply). */
@Embeddable
public class PersonTerms {

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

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
