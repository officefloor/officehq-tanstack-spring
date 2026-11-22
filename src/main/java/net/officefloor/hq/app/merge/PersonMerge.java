package net.officefloor.hq.app.merge;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A merge of a person into another on the same sheet: who made it, the sheet's today it was made on,
 * and what moved (the claims, with where each was listed before, the merged person's own aliases,
 * and the alias their name became), so it can be undone.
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

    @Column(name = "merged_by", nullable = false)
    private String mergedBy;

    @Column(name = "merged_on", nullable = false)
    private LocalDate mergedOn;

    /** The alias the merged person's name became; null when none was kept. */
    @Column(name = "name_alias_id")
    private Long nameAliasId;

    @Column(name = "undone", nullable = false)
    private boolean undone;

    /** The claims moved, each with the place it was listed at before. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_merge_claim", joinColumns = @JoinColumn(name = "merge_id"))
    @MapKeyColumn(name = "claim_id")
    @Column(name = "listed")
    private Map<Long, Long> claims = new HashMap<>();

    /** The merged person's own aliases moved to the other. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_merge_alias", joinColumns = @JoinColumn(name = "merge_id"))
    @Column(name = "alias_id")
    private Set<Long> aliases = new HashSet<>();

    protected PersonMerge() {
    }

    public PersonMerge(String sheetId, Long fromId, Long intoId, String mergedBy, LocalDate mergedOn,
            Long nameAliasId, Map<Long, Long> claims, Set<Long> aliases) {
        this.sheetId = sheetId;
        this.fromId = fromId;
        this.intoId = intoId;
        this.mergedBy = mergedBy;
        this.mergedOn = mergedOn;
        this.nameAliasId = nameAliasId;
        this.claims.putAll(claims);
        this.aliases.addAll(aliases);
    }

    public Long getId() {
        return id;
    }

    public Long getFromId() {
        return fromId;
    }

    public Long getIntoId() {
        return intoId;
    }

    public String getMergedBy() {
        return mergedBy;
    }

    public LocalDate getMergedOn() {
        return mergedOn;
    }

    public Long getNameAliasId() {
        return nameAliasId;
    }

    public boolean isUndone() {
        return undone;
    }

    public void markUndone() {
        this.undone = true;
    }

    public Map<Long, Long> getClaims() {
        return claims;
    }

    public Set<Long> getAliases() {
        return aliases;
    }
}
