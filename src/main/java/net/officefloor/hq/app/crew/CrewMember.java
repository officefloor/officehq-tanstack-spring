package net.officefloor.hq.app.crew;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import net.officefloor.hq.app.person.Person;

/** A member of a crew: a person of the sheet, at most once per crew and never its lead. */
@Entity
@Table(name = "crew_member")
public class CrewMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "crew_id", nullable = false, updatable = false)
    private Crew crew;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "person_id", nullable = false, updatable = false)
    private Person person;

    protected CrewMember() {
    }

    public CrewMember(Crew crew, Person person) {
        this.crew = crew;
        this.person = person;
    }

    public Long getId() {
        return id;
    }

    public Crew getCrew() {
        return crew;
    }

    public Person getPerson() {
        return person;
    }
}
