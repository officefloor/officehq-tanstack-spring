package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** A merge of a person into another: who made it, on which sheet-today, where the merged person is
 *  parked, and which claims and aliases came from them, so the last merge into a person can be undone. */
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

    @Column(name = "merged_by", nullable = false)
    private String mergedBy;

    @Column(name = "merged_on", nullable = false)
    private LocalDate mergedOn;

    @Column(name = "parked_sheet_id", nullable = false)
    private String parkedSheetId;

    @Column(name = "claim_ids", nullable = false)
    private String claimIds = "";

    @Column(name = "alias_ids", nullable = false)
    private String aliasIds = "";

    @Column(name = "name_alias_id")
    private Long nameAliasId;

    @Column(name = "undone", nullable = false)
    private boolean undone;

    protected PersonMerge() {}

    public PersonMerge(String sheetId, Long fromId, Long intoId, String fromName, String mergedBy,
            LocalDate mergedOn, String parkedSheetId) {
        this.sheetId = sheetId;
        this.fromId = fromId;
        this.intoId = intoId;
        this.fromName = fromName;
        this.mergedBy = mergedBy;
        this.mergedOn = mergedOn;
        this.parkedSheetId = parkedSheetId;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public Long getFromId() { return fromId; }

    public Long getIntoId() { return intoId; }

    public String getFromName() { return fromName; }

    public String getMergedBy() { return mergedBy; }

    public LocalDate getMergedOn() { return mergedOn; }

    public String getParkedSheetId() { return parkedSheetId; }

    public void setParkedSheetId(String parkedSheetId) { this.parkedSheetId = parkedSheetId; }

    public List<Long> getClaimIds() { return parse(claimIds); }

    public void setClaimIds(Collection<Long> ids) { this.claimIds = join(ids); }

    public List<Long> getAliasIds() { return parse(aliasIds); }

    public void setAliasIds(Collection<Long> ids) { this.aliasIds = join(ids); }

    public Long getNameAliasId() { return nameAliasId; }

    public void setNameAliasId(Long nameAliasId) { this.nameAliasId = nameAliasId; }

    public boolean isUndone() { return undone; }

    public void markUndone() { this.undone = true; }

    private static List<Long> parse(String ids) {
        if (ids == null || ids.isBlank()) {
            return List.of();
        }
        return Arrays.stream(ids.split(",")).map(Long::valueOf).toList();
    }

    private static String join(Collection<Long> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }
}
