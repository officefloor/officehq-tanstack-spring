package net.officefloor.hq.app.claims;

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

    @Column(name = "by_user", nullable = false, length = 200)
    private String byUser;

    @Column(name = "on_date", nullable = false)
    private LocalDate onDate;

    @Column(name = "text", nullable = false, length = 1000)
    private String text;

    protected ClaimComment() {}

    public ClaimComment(String sheetId, Long claimId, String byUser, LocalDate onDate, String text) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.byUser = byUser;
        this.onDate = onDate;
        this.text = text;
    }

    public Long getClaimId() { return claimId; }
    /** Move the comment, as its claim is transferred, to {@code sheetId}. */
    public void transferTo(String sheetId) { this.sheetId = sheetId; }
    public String getText() { return text; }

    /** The line as shown: {@code <user> on <date>: <text>}. */
    public String line() {
        return byUser + " on " + onDate + ": " + text;
    }
}
