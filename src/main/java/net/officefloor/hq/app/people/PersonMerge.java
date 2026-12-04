package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A merge of a person into another, kept so it can be undone: who made it, on which sheet-today,
 * the claims that came from the merged person (with their place in the list before), the alias
 * their name became and their own aliases (all now the other's).
 */
@Entity
@Table(name = "person_merge")
public class PersonMerge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "into_id", nullable = false)
    private Long intoId;

    @Column(name = "made_by", nullable = false)
    private String madeBy;

    @Column(name = "made_on")
    private LocalDate madeOn;

    /** The claims that came from the merged person: id:listed, comma separated. */
    @Column(name = "claims", nullable = false)
    private String claims;

    @Column(name = "name_alias_id")
    private Long nameAliasId;

    /** The merged person's own aliases, now the other's: ids, comma separated. */
    @Column(name = "alias_ids", nullable = false)
    private String aliasIds;

    @Column(name = "undone", nullable = false)
    private boolean undone;

    protected PersonMerge() {
    }

    public PersonMerge(String sheetId, Long personId, Long intoId, String madeBy, LocalDate madeOn,
            Map<Long, Long> claimsListed, Long nameAliasId, List<Long> aliasIds) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.intoId = intoId;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.claims = claimsListed.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue())
                .collect(Collectors.joining(","));
        this.nameAliasId = nameAliasId;
        this.aliasIds = aliasIds.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    public Long getId() {
        return id;
    }

    public Long getPersonId() {
        return personId;
    }

    public Long getIntoId() {
        return intoId;
    }

    public String getMadeBy() {
        return madeBy;
    }

    public LocalDate getMadeOn() {
        return madeOn;
    }

    /** The claims that came from the merged person, each with its place in the list before. */
    public Map<Long, Long> getClaims() {
        Map<Long, Long> out = new LinkedHashMap<>();
        if (!claims.isEmpty()) {
            for (String pair : claims.split(",")) {
                String[] p = pair.split(":");
                out.put(Long.valueOf(p[0]), Long.valueOf(p[1]));
            }
        }
        return out;
    }

    public Long getNameAliasId() {
        return nameAliasId;
    }

    public List<Long> getAliasIds() {
        return aliasIds.isEmpty() ? List.of() : Arrays.stream(aliasIds.split(",")).map(Long::valueOf).toList();
    }

    public boolean isUndone() {
        return undone;
    }

    public void markUndone() {
        this.undone = true;
    }
}
