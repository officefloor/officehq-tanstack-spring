package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** A person's own terms (days; null: none of their own) from a date until their next dated terms. */
@Embeddable
public class DatedTerms {

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "terms")
    private Integer terms;

    protected DatedTerms() {
    }

    public DatedTerms(LocalDate from, Integer terms) {
        this.from = from;
        this.terms = terms;
    }

    public LocalDate getFrom() {
        return from;
    }

    public Integer getTerms() {
        return terms;
    }

    void setTerms(Integer terms) {
        this.terms = terms;
    }
}
