package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** A merge of one person into another on a sheet, kept so it can be undone (see {@link PersonService#undoMerge}). */
@Entity
@Table(name = "person_merge")
public class PersonMerge {

    /** The sheet merged people are parked on while their merge may still be undone: never loaded through the screens. */
    public static final String PARKED_SHEET = "~merged";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "into_id", nullable = false)
    private Long intoId;

    @Column(name = "from_id", nullable = false)
    private Long fromId;

    @Column(name = "from_name", nullable = false)
    private String fromName;

    @Column(name = "by_user", nullable = false)
    private String byUser;

    @Column(name = "on_date", nullable = false)
    private LocalDate onDate;

    @Column(name = "claim_ids", nullable = false, length = 100000)
    private String claimIds;

    @Column(name = "alias_ids", nullable = false, length = 100000)
    private String aliasIds;

    @Column(name = "aliases", nullable = false, length = 100000)
    private String aliases;

    protected PersonMerge() {}

    public PersonMerge(String sheetId, Long intoId, Long fromId, String fromName, String byUser, LocalDate onDate,
                       List<Long> claimIds, List<Long> aliasIds, List<String> aliases) {
        this.sheetId = sheetId;
        this.intoId = intoId;
        this.fromId = fromId;
        this.fromName = fromName;
        this.byUser = byUser;
        this.onDate = onDate;
        this.claimIds = ids(claimIds);
        this.aliasIds = ids(aliasIds);
        this.aliases = String.join("\n", aliases);
    }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public Long getIntoId() { return intoId; }
    public Long getFromId() { return fromId; }
    public String getFromName() { return fromName; }
    public String getByUser() { return byUser; }
    public LocalDate getOnDate() { return onDate; }
    /** The claims that came from the merged person. */
    public List<Long> getClaimIds() { return parse(claimIds); }
    /** The alias rows the merge gave the other person. */
    public List<Long> getAliasIds() { return parse(aliasIds); }
    /** The merged person's own aliases, in order. */
    public List<String> getAliases() { return aliases.isEmpty() ? List.of() : List.of(aliases.split("\n")); }

    private static String ids(List<Long> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static List<Long> parse(String text) {
        return text == null || text.isEmpty() ? List.of()
                : Arrays.stream(text.split(",")).map(Long::valueOf).toList();
    }
}
