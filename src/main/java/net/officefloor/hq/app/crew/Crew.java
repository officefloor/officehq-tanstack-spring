package net.officefloor.hq.app.crew;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

/** One of the sheet's crews: a name (once per sheet), its lead and its members, in the order added. */
@Entity
@Table(name = "crew")
public class Crew {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "lead_person_id", nullable = false)
    private Long leadId;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "crew_id", nullable = false)
    @OrderBy("id ASC")
    private List<CrewMember> members = new ArrayList<>();

    protected Crew() {}

    public Crew(String sheetId, String name, Long leadId) {
        this.sheetId = sheetId;
        this.name = name;
        this.leadId = leadId;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public String getName() { return name; }

    public Long getLeadId() { return leadId; }

    public List<CrewMember> getMembers() { return members; }

    /**
     * A merge: the merged person's place in the crew goes to the other. Leading it, the other leads
     * it (leaving its members if among them); a member, the other is a member in their place, unless
     * already the lead or a member.
     */
    public void mergePerson(Long from, Long into) {
        if (from.equals(leadId)) {
            leadId = into;
            members.removeIf(m -> into.equals(m.getPersonId()));
            return;
        }
        CrewMember merged = members.stream().filter(m -> from.equals(m.getPersonId())).findFirst().orElse(null);
        if (merged == null) return;
        boolean already = into.equals(leadId) || members.stream().anyMatch(m -> into.equals(m.getPersonId()));
        if (already) {
            members.remove(merged);
        } else {
            merged.moveTo(into);
        }
    }
}
