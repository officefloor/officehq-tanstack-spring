package net.officefloor.hq.app.claims;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** One comment on a claim: its text, the user who wrote it and the sheet's today when it was written. */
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
    private String by;

    @Column(name = "written_on", nullable = false)
    private LocalDate on;

    @Column(name = "text", nullable = false)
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

    /** The line as the screen shows it: &lt;user&gt; on &lt;date&gt;: &lt;text&gt;. */
    public String line() {
        return by + " on " + on + ": " + text;
    }
}
