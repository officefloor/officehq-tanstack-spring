package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** A merge of a person into another, kept so the last merge into a person can be undone on the
 *  sheet-today it was made: the merged person as they were, the claims that moved and the aliases
 *  the other gained from them. */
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

    @Column(name = "from_id", nullable = false)
    private Long fromId;

    @Column(name = "made_by", nullable = false)
    private String madeBy;

    /** The sheet's today when the merge was made. */
    @Column(name = "made_on", nullable = false)
    private LocalDate madeOn;

    /** The ids of the claims that moved, comma separated. */
    @Lob
    @Column(name = "claim_ids")
    private String claimIds;

    /** The aliases the other gained from the merged person (that they did not have), one per line. */
    @Lob
    @Column(name = "added_aliases")
    private String addedAliases;

    /** The merged person as they were, as JSON. */
    @Lob
    @Column(name = "payload", nullable = false)
    private String payload;

    protected PersonMerge() {
    }

    public PersonMerge(String sheetId, Long intoId, Long fromId, String madeBy, LocalDate madeOn,
            Collection<Long> claimIds, Collection<String> addedAliases, String payload) {
        this.sheetId = sheetId;
        this.intoId = intoId;
        this.fromId = fromId;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.claimIds = claimIds.stream().map(String::valueOf).collect(Collectors.joining(","));
        this.addedAliases = String.join("\n", addedAliases);
        this.payload = payload;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getIntoId() {
        return intoId;
    }

    public Long getFromId() {
        return fromId;
    }

    public String getMadeBy() {
        return madeBy;
    }

    public LocalDate getMadeOn() {
        return madeOn;
    }

    public List<Long> getClaimIds() {
        return claimIds == null || claimIds.isEmpty() ? List.of()
                : Arrays.stream(claimIds.split(",")).map(Long::valueOf).toList();
    }

    public List<String> getAddedAliases() {
        return addedAliases == null || addedAliases.isEmpty() ? List.of() : List.of(addedAliases.split("\n"));
    }

    public String getPayload() {
        return payload;
    }
}
