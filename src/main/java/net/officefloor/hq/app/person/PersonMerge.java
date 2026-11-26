package net.officefloor.hq.app.person;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/**
 * A merge of one person into another on a sheet, kept so the steward who made it may undo it on the
 * sheet's today it was made: who was merged, into whom, and the claims that came from them.
 */
@Entity
@Table(name = "person_merge")
public class PersonMerge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "into_id", nullable = false)
    private Long intoId;

    /** The merged person, kept aside until the merge is undone. */
    @Column(name = "person_id", nullable = false)
    private Long personId;

    /** The sheet's today the merge was made on. */
    @Column(name = "made_on", nullable = false)
    private LocalDate madeOn;

    @Column(name = "made_by", nullable = false)
    private String madeBy;

    /** The claims that came from the merged person. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_merge_claim", joinColumns = @JoinColumn(name = "merge_id"))
    @Column(name = "claim_id", nullable = false)
    private Set<Long> claimIds = new HashSet<>();

    protected PersonMerge() {}

    public PersonMerge(String sheetId, Long intoId, Long personId, LocalDate madeOn, String madeBy, Set<Long> claimIds) {
        this.sheetId = sheetId;
        this.intoId = intoId;
        this.personId = personId;
        this.madeOn = madeOn;
        this.madeBy = madeBy;
        this.claimIds = new HashSet<>(claimIds);
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public Long getIntoId() { return intoId; }

    public Long getPersonId() { return personId; }

    public LocalDate getMadeOn() { return madeOn; }

    public String getMadeBy() { return madeBy; }

    public Set<Long> getClaimIds() { return Set.copyOf(claimIds); }

    /** The sheet the merged person is kept aside on until the merge is undone: one of their own. */
    public static String asideSheetId(Long personId) { return "~merged." + personId; }
}
