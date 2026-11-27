package net.officefloor.hq.app.crew;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.person.Person;

/** One of a sheet's crews: a trimmed name (at most once per sheet), its lead and its members. */
@Entity
@Table(name = "crew")
public class Crew {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false, updatable = false)
    private String sheetId;

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    /** The crew's lead; null once the lead has left the sheet (transferred away). */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "lead_id")
    private Person lead;

    @OneToMany(mappedBy = "crew", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<CrewMember> members = new ArrayList<>();

    protected Crew() {
    }

    public Crew(String sheetId, String name, Person lead) {
        this.sheetId = sheetId;
        this.name = name;
        this.lead = lead;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getName() {
        return name;
    }

    public Person getLead() {
        return lead;
    }

    /** The crew's members, in the order they were added (the lead not among them). */
    public List<CrewMember> getMembers() {
        return members;
    }
}
