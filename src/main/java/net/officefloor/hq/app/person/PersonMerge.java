package net.officefloor.hq.app.person;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** A merge of one person into another on a sheet, kept so the steward who made it can undo it on
 *  the same sheet-today: the merged person's own rows as they stood, and the claims that moved. */
@Entity
@Table(name = "person_merge")
public class PersonMerge {

    /** A claim that moved with the merged person, and where it was listed before. */
    @Embeddable
    public static class MovedClaim {

        @Column(name = "claim_id", nullable = false)
        private Long claimId;

        @Column(name = "list_order")
        private Long listOrder;

        protected MovedClaim() {
        }

        public MovedClaim(Long claimId, Long listOrder) {
            this.claimId = claimId;
            this.listOrder = listOrder;
        }

        public Long getClaimId() {
            return claimId;
        }

        public Long getListOrder() {
            return listOrder;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "from_id", nullable = false)
    private Long fromId;

    @Column(name = "into_id", nullable = false)
    private Long intoId;

    @Column(name = "from_name", nullable = false)
    private String fromName;

    @Column(name = "made_by", nullable = false)
    private String madeBy;

    @Column(name = "made_on", nullable = false)
    private LocalDate madeOn;

    @Column(nullable = false)
    private boolean undone;

    /** The merged person's own rows as they stood before the merge (see {@link PersonRows}). */
    @Lob
    @Column(name = "person_rows", nullable = false)
    private byte[] personRows;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_merge_claim", joinColumns = @JoinColumn(name = "merge_id"))
    private List<MovedClaim> claims = new ArrayList<>();

    protected PersonMerge() {
    }

    public PersonMerge(String sheetId, Long fromId, Long intoId, String fromName, String madeBy, LocalDate madeOn,
            byte[] personRows, List<MovedClaim> claims) {
        this.sheetId = sheetId;
        this.fromId = fromId;
        this.intoId = intoId;
        this.fromName = fromName;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.personRows = personRows;
        this.claims.addAll(claims);
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getFromId() {
        return fromId;
    }

    public Long getIntoId() {
        return intoId;
    }

    public String getFromName() {
        return fromName;
    }

    public String getMadeBy() {
        return madeBy;
    }

    public LocalDate getMadeOn() {
        return madeOn;
    }

    public boolean isUndone() {
        return undone;
    }

    public void markUndone() {
        this.undone = true;
    }

    public byte[] getPersonRows() {
        return personRows;
    }

    public List<MovedClaim> getClaims() {
        return claims;
    }
}
