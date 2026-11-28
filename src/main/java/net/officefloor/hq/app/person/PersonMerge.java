package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * A merge of one person into another on a sheet, kept so the steward who made it can undo it on the
 * same sheet-today: what the merged person was, which claims moved, and which aliases the other was
 * given.
 */
@Entity
@Table(name = "person_merge")
public class PersonMerge {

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

    @Column(name = "by_user", nullable = false)
    private String by;

    /** The sheet's today when the merge was made. */
    @Column(name = "made_on", nullable = false)
    private LocalDate madeOn;

    @Column(name = "undone", nullable = false)
    private boolean undone;

    /** The merged person's own stored rows, as JSON (table to rows, each row its columns as text). */
    @Lob
    @Column(name = "person_rows", nullable = false)
    private String personRows;

    /** The claims that moved: id:list-rank, comma separated. */
    @Lob
    @Column(name = "claims", nullable = false)
    private String claims;

    /** The ids of the alias records the merge gave the person merged into, comma separated. */
    @Lob
    @Column(name = "alias_ids", nullable = false)
    private String aliasIds;

    protected PersonMerge() {
    }

    public PersonMerge(String sheetId, Long fromId, Long intoId, String fromName, String by, LocalDate madeOn,
            String personRows, String claims, String aliasIds) {
        this.sheetId = sheetId;
        this.fromId = fromId;
        this.intoId = intoId;
        this.fromName = fromName;
        this.by = by;
        this.madeOn = madeOn;
        this.personRows = personRows;
        this.claims = claims;
        this.aliasIds = aliasIds;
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

    public String getBy() {
        return by;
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

    public String getPersonRows() {
        return personRows;
    }

    public String getClaims() {
        return claims;
    }

    public String getAliasIds() {
        return aliasIds;
    }
}
