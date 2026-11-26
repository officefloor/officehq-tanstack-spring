package net.officefloor.hq.app.crew;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A crew's member: a person, at most once per crew and never its lead. */
@Entity
@Table(name = "crew_member")
public class CrewMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    protected CrewMember() {}

    public CrewMember(Long personId) {
        this.personId = personId;
    }

    public Long getId() { return id; }

    public Long getPersonId() { return personId; }

    /** A merge: the member is now the person merged into. */
    void moveTo(Long personId) { this.personId = personId; }
}
