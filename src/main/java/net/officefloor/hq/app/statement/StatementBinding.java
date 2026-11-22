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

/**
 * One time a person's claims were bound or freed: a statement taken binds the claims listed (with
 * their figures) and frees the rest; a statement cancelled frees them all (none listed). Kept with
 * the sheet's today then, so which claims were bound as of a date can be told.
 */
@Entity
@Table(name = "statement_binding")
public class StatementBinding {

    /** A claim bound, and the figure it was bound to (null: none). */
    @Embeddable
    public static class Bound {
        @Column(name = "claim_id", nullable = false)
        private Long claimId;

        @Column(name = "stated_due", precision = 14, scale = 2)
        private BigDecimal statedDue;

        protected Bound() {
        }

        public Bound(Long claimId, BigDecimal statedDue) {
            this.claimId = claimId;
            this.statedDue = statedDue;
        }

        public Long getClaimId() {
            return claimId;
        }

        public BigDecimal getStatedDue() {
            return statedDue;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    /** The sheet's today when the claims were bound or freed. */
    @Column(name = "on_date", nullable = false)
    private LocalDate on;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "statement_binding_claim", joinColumns = @JoinColumn(name = "binding_id"))
    private List<Bound> claims = new ArrayList<>();

    protected StatementBinding() {
    }

    public StatementBinding(String sheetId, Long personId, LocalDate on, List<Bound> claims) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.on = on;
        this.claims = new ArrayList<>(claims);
    }

    public LocalDate getOn() {
        return on;
    }

    public List<Bound> getClaims() {
        return claims;
    }
}
