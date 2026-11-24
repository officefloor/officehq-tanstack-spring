package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A person's own terms in days (null: none) in force from its from-date until the person's next
 *  later from-date. */
@Entity
@Table(name = "person_terms")
public class PersonTerms {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "terms")
    private Integer terms;

    protected PersonTerms() {}

    PersonTerms(LocalDate fromDate, Integer terms) {
        this.fromDate = fromDate;
        this.terms = terms;
    }

    public LocalDate getFromDate() { return fromDate; }

    public Integer getTerms() { return terms; }

    void setTerms(Integer terms) { this.terms = terms; }
}
