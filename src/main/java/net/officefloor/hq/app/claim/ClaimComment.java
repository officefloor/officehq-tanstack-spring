package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A comment on a claim: its text, the user who wrote it and the sheet's today when it was written. */
@Entity
@Table(name = "claim_comment")
public class ClaimComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "claim_id", nullable = false)
    private Long claimId;

    @Column(name = "text", nullable = false, length = 1000)
    private String text;

    @Column(name = "written_by", nullable = false, length = 200)
    private String writtenBy;

    @Column(name = "written_on", nullable = false)
    private LocalDate writtenOn;

    protected ClaimComment() {
    }

    public ClaimComment(String sheetId, Long claimId, String text, String writtenBy, LocalDate writtenOn) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.text = text;
        this.writtenBy = writtenBy;
        this.writtenOn = writtenOn;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getClaimId() {
        return claimId;
    }

    public String getText() {
        return text;
    }

    public String getWrittenBy() {
        return writtenBy;
    }

    public LocalDate getWrittenOn() {
        return writtenOn;
    }
}
