package net.officefloor.hq.app.statement;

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
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** One binding of a person's claims, made while the sheet's today was {@code recordedOn}: the claims
 *  a statement bound, each to its figure (the rest unbound), or none at all when a statement was
 *  cancelled. The claims bound at the end of a date are those of the last binding made by then. */
@Entity
@Table(name = "statement_binding")
public class StatementBinding {

    /** A claim bound, and the figure it was bound to (null: n/a). */
    @Embeddable
    public static class Bound {

        @Column(name = "claim_id", nullable = false)
        private Long claimId;

        @Column(name = "stated_due", precision = 14, scale = 2)
        private BigDecimal statedDue;

        protected Bound() {}

        public Bound(Long claimId, BigDecimal statedDue) {
            this.claimId = claimId;
            this.statedDue = statedDue;
        }

        public Long getClaimId() { return claimId; }

        public BigDecimal getStatedDue() { return statedDue; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "recorded_on", nullable = false)
    private LocalDate recordedOn;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "statement_binding_claim", joinColumns = @JoinColumn(name = "binding_id"))
    private List<Bound> bound = new ArrayList<>();

    protected StatementBinding() {}

    public StatementBinding(String sheetId, Long personId, LocalDate recordedOn, List<Bound> bound) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.recordedOn = recordedOn;
        this.bound.addAll(bound);
    }

    public Long getId() { return id; }

    /** Moves the binding, with the person, to another sheet. */
    public void moveToSheet(String sheetId) { this.sheetId = sheetId; }

    public LocalDate getRecordedOn() { return recordedOn; }

    public List<Bound> getBound() { return bound; }

    /** The person's claims bound now (each to its figure), as a binding made on the date. */
    public static StatementBinding ofNow(String sheetId, Long personId, LocalDate recordedOn,
            List<net.officefloor.hq.app.claim.Claim> own) {
        List<Bound> bound = new ArrayList<>();
        for (net.officefloor.hq.app.claim.Claim claim : own) {
            if (claim.isStated()) {
                bound.add(new Bound(claim.getId(), claim.getStatedDue()));
            }
        }
        return new StatementBinding(sheetId, personId, recordedOn, bound);
    }
}
