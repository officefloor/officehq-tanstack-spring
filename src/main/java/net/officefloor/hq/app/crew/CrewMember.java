package net.officefloor.hq.app.crew;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A person's place in a crew (other than its lead). */
@Entity
@Table(name = "crew_member")
public class CrewMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "crew_id", nullable = false)
    private Long crewId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    protected CrewMember() {
    }

    public CrewMember(String sheetId, Long crewId, Long personId) {
        this.sheetId = sheetId;
        this.crewId = crewId;
        this.personId = personId;
    }

    public Long getCrewId() {
        return crewId;
    }

    /** Move this place to person `personId` (a merge moves the merged person's crew places). */
    public void moveTo(Long personId) {
        this.personId = personId;
    }

    public Long getPersonId() {
        return personId;
    }
}
