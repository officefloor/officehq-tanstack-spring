package net.officefloor.hq.app.claim;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A comment on a claim: its text, the user who wrote it and the sheet's today then. Never changed once written. */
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
    private String by;

    @Column(name = "on_date", nullable = false)
    private LocalDate on;

    @Column(nullable = false, length = 1000)
    private String text;

    protected ClaimComment() {
    }

    public ClaimComment(String sheetId, Long claimId, String by, LocalDate on, String text) {
        this.sheetId = sheetId;
        this.claimId = claimId;
        this.by = by;
        this.on = on;
        this.text = text;
    }

    public Long getClaimId() {
        return claimId;
    }

    public String getBy() {
        return by;
    }

    public LocalDate getOn() {
        return on;
    }

    public String getText() {
        return text;
    }

    /** The comment as shown: {@code <user> on <date>: <text>}. */
    public String line() {
        return by + " on " + on + ": " + text;
    }
}
