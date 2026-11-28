package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A person's own terms (days; none: their grade's, else the sheet's) applying from a from-date. */
@Entity
@Table(name = "person_terms")
public class PersonTerms {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "terms")
    private Integer terms;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    protected PersonTerms() {
    }

    PersonTerms(Integer terms, LocalDate fromDate) {
        this.terms = terms;
        this.fromDate = fromDate;
    }

    public Integer getTerms() {
        return terms;
    }

    void setTerms(Integer terms) {
        this.terms = terms;
    }

    public LocalDate getFromDate() {
        return fromDate;
    }
}
