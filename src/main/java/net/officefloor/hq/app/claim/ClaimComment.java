package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** One comment on a claim: its text, the user who wrote it and the sheet's today then. */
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

    @Column(name = "written_by", nullable = false)
    private String writtenBy;

    @Column(name = "written_on", nullable = false)
    private LocalDate writtenOn;

    @Column(name = "text", nullable = false)
    private String text;

    protected ClaimComment() {}

    public ClaimComment(String sheetId, Long claimId, String writtenBy, LocalDate writtenOn, String text) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.writtenBy = writtenBy;
        this.writtenOn = writtenOn;
        this.text = text;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public Long getClaimId() { return claimId; }

    public String getWrittenBy() { return writtenBy; }

    public LocalDate getWrittenOn() { return writtenOn; }

    public String getText() { return text; }

    /** The comment as the screen shows it: {@code <user> on <date>: <text>}. */
    public String line() {
        return writtenBy + " on " + writtenOn + ": " + text;
    }
}
