package net.officefloor.hq.app.person;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A person on a sheet, with a name and a dated grade (A, B or C): the first grade they were given
 * applies from the beginning of time, and each later one from its from-date until the next.
 */
@Entity
@Table(name = "person")
public class Person {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "name", nullable = false)
    private String name;

    /** The first grade the person was given: in force from the beginning of time. */
    @Column(name = "grade", nullable = false)
    private String grade;

    /** The grades recorded since, by the date each is in force from. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_grade", joinColumns = @JoinColumn(name = "person_id"))
    @MapKeyColumn(name = "from_date")
    @Column(name = "grade", nullable = false)
    private Map<LocalDate, String> gradesFrom = new HashMap<>();

    /** The person's own terms in days; null when they have none (their grade's or the sheet's apply). */
    @Column(name = "terms")
    private Integer terms;

    /** The terms recorded since, by the date each is in force from; {@link #NO_TERMS} records none. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_terms", joinColumns = @JoinColumn(name = "person_id"))
    @MapKeyColumn(name = "from_date")
    @Column(name = "terms", nullable = false)
    private Map<LocalDate, Integer> termsFrom = new HashMap<>();

    /** Stored for a dated record of no terms. */
    private static final int NO_TERMS = -1;

    /** The person's contact, trimmed and lower-cased; null when they have none. */
    @Column(name = "contact")
    private String contact;

    /** The person's tags: trimmed, lower-cased, repeats dropped, sorted and comma-separated; null when none. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The date the person is retired from; null when not retired. Set at all means retired. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /**
     * The person's holds, in the order they were added: their OPEN claims dated within one (and not
     * bound by a statement) count in no live total.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_hold", joinColumns = @JoinColumn(name = "person_id"))
    @OrderColumn(name = "idx")
    private List<Hold> holds = new ArrayList<>();

    /** The person's past retirements, in the order they were unretired. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_retirement", joinColumns = @JoinColumn(name = "person_id"))
    @OrderColumn(name = "idx")
    private List<Retirement> retirements = new ArrayList<>();

    /** The other names the person goes by; unique on the sheet with the names, ignoring case. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_alias", joinColumns = @JoinColumn(name = "person_id"))
    @Column(name = "alias", nullable = false)
    private java.util.Set<String> aliases = new java.util.HashSet<>();

    /** The sheet the person was transferred from; null for anyone not transferred in. */
    @Column(name = "origin_sheet_id")
    private String originSheetId;

    /** The sheet's today on which the person arrived by transfer; null for anyone not transferred in. */
    @Column(name = "arrived_on")
    private java.time.LocalDate arrivedOn;

    /** The reason of the steward's flag on the person; null when never flagged. */
    @Column(name = "flag_reason", length = 200)
    private String flagReason;

    /** The last day (of the sheet's today) the flag is in force; null when never flagged. */
    @Column(name = "flag_until")
    private LocalDate flagUntil;

    /** The user who may approve or reject the person's PENDING claims as a steward may; null when none. */
    @Column(name = "approver", length = 100)
    private String approver;

    /** The person's place in the sheet's list, lowest first: only the order matters, not the value. */
    // Moving a person in the list is not an edit of them: an editor open on them may still save.
    @org.hibernate.annotations.OptimisticLock(excluded = true)
    @Column(name = "position", nullable = false)
    private long position;

    /** Goes up by one on each save; an editor holding an older version may not save. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Person() {}

    public Person(String sheetId, String name, String grade) {
        this.sheetId = sheetId;
        this.name = name;
        this.grade = grade;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public String getName() { return name; }

    public void setName(String name) { this.name = name; }

    /** The first grade the person was given, in force from the beginning of time. */
    public String getFirstGrade() { return grade; }

    /** The grades recorded since the first, by from-date, earliest first. */
    public TreeMap<LocalDate, String> getGradesFrom() { return new TreeMap<>(gradesFrom); }

    /** The grade in force on {@code date}: the one with the latest from-date on or before it, else the first. */
    public String gradeOn(LocalDate date) {
        Map.Entry<LocalDate, String> e = getGradesFrom().floorEntry(date);
        return e != null ? e.getValue() : grade;
    }

    /** Records {@code grade} from {@code from}, replacing any grade recorded from that same date. */
    public void setGradeFrom(LocalDate from, String grade) { gradesFrom.put(from, grade); }

    /**
     * Makes every grade record of {@code from} (the first grade and each dated one) {@code into}.
     * Returns whether any record changed.
     */
    public boolean replaceGrade(String from, String into) {
        boolean changed = false;
        if (from.equals(grade)) {
            grade = into;
            changed = true;
        }
        for (Map.Entry<LocalDate, String> e : gradesFrom.entrySet()) {
            if (from.equals(e.getValue())) {
                e.setValue(into);
                changed = true;
            }
        }
        return changed;
    }

    /** The person's own terms in days from the beginning of time; null when they have none. */
    public Integer getTerms() { return terms; }

    public void setTerms(Integer terms) { this.terms = terms; }

    /** The terms recorded since the beginning-of-time ones, by from-date, earliest first (null: none). */
    public TreeMap<LocalDate, Integer> getTermsFrom() {
        TreeMap<LocalDate, Integer> out = new TreeMap<>();
        termsFrom.forEach((d, t) -> out.put(d, t == NO_TERMS ? null : t));
        return out;
    }

    /** Records {@code terms} (null: none) from {@code from}, replacing any recorded from that same date. */
    public void setTermsFrom(LocalDate from, Integer terms) { termsFrom.put(from, terms == null ? NO_TERMS : terms); }

    /** The person's own terms in force on {@code date}: those with the latest from-date on or before it, else the first; null: none. */
    public Integer termsOn(LocalDate date) {
        if (date == null) return terms;
        Map.Entry<LocalDate, Integer> e = new TreeMap<>(termsFrom).floorEntry(date);
        if (e == null) return terms;
        return e.getValue() == NO_TERMS ? null : e.getValue();
    }

    /** The person's contact, trimmed and lower-cased; null when they have none. */
    public String getContact() { return contact; }

    public void setContact(String contact) { this.contact = contact; }

    /** The person's tags, sorted; empty when they have none. */
    public List<String> getTags() {
        return tags == null || tags.isEmpty() ? List.of() : List.of(tags.split(","));
    }

    /** Sets the person's tags, already cleaned; empty is none. */
    public void setTags(List<String> tags) {
        this.tags = tags == null || tags.isEmpty() ? null : String.join(",", tags);
    }

    public LocalDate getRetiredFrom() { return retiredFrom; }

    public void setRetiredFrom(LocalDate retiredFrom) { this.retiredFrom = retiredFrom; }

    public boolean isRetired() { return retiredFrom != null; }

    /** Whether the person's retirement date has been reached on {@code today} (on or after it). */
    public boolean retiredOn(LocalDate today) {
        return retiredFrom != null && today != null && !today.isBefore(retiredFrom);
    }

    /** The person's past retirements, in the order they were unretired. */
    public List<Retirement> getRetirements() { return List.copyOf(retirements); }

    /** Ends the person's retirement on {@code on}, keeping it as a past one from its from-date to then. */
    public void unretire(LocalDate on) {
        retirements.add(new Retirement(retiredFrom, on));
        retiredFrom = null;
    }

    /**
     * Whether no claim dated {@code date} may be theirs: it is after their retirement date, or after
     * the from-date and before the to-date of a past retirement.
     */
    public boolean retiredAt(LocalDate date) {
        return (retiredFrom != null && date.isAfter(retiredFrom))
                || retirements.stream().anyMatch(r -> r.bars(date));
    }

    /** Whether the person has any hold at all. */
    public boolean isHeld() { return !holds.isEmpty(); }

    /** The person's holds, in the order they were added. */
    public List<Hold> getHolds() { return List.copyOf(holds); }

    /** Adds a hold from {@code from} to {@code to} (none: open-ended). */
    public void addHold(LocalDate from, LocalDate to) { holds.add(new Hold(from, to)); }

    /** Whether {@code date} falls within any of the person's holds. */
    public boolean heldOn(LocalDate date) { return holds.stream().anyMatch(h -> h.covers(date)); }

    /** The person's aliases, sorted as names are compared (ignoring case). */
    public List<String> getAliases() {
        return aliases.stream().sorted(String.CASE_INSENSITIVE_ORDER.thenComparing(java.util.Comparator.naturalOrder())).toList();
    }

    /** Whether {@code text} is one of the person's aliases, ignoring case. */
    public boolean hasAlias(String text) { return aliases.stream().anyMatch(a -> a.equalsIgnoreCase(text)); }

    public void addAlias(String alias) { aliases.add(alias); }

    /** Removes the alias, ignoring case; returns whether they had it. */
    public boolean removeAlias(String alias) { return aliases.removeIf(a -> a.equalsIgnoreCase(alias)); }

    /**
     * Sets the person aside on a sheet of their own after being merged into another: their holds and
     * contact are dropped, and they are on no sheet anyone works on until the merge is undone.
     */
    public void setAside(String asideSheetId) {
        holds.clear();
        contact = null;
        sheetId = asideSheetId;
    }

    /** Brings a person set aside by a merge back onto the sheet, at {@code position} in its list. */
    public void bringBack(String sheetId, long position) {
        this.sheetId = sheetId;
        this.position = position;
    }

    /** The sheet the person was transferred from; null for anyone not transferred in. */
    public String getOriginSheetId() { return originSheetId; }

    public void setOriginSheetId(String originSheetId) { this.originSheetId = originSheetId; }

    /** The sheet's today on which the person arrived by transfer; null for anyone not transferred in. */
    public java.time.LocalDate getArrivedOn() { return arrivedOn; }

    public void setArrivedOn(java.time.LocalDate arrivedOn) { this.arrivedOn = arrivedOn; }

    public long getVersion() { return version; }

    /** The person's place in the sheet's list, lowest first. */
    public long getPosition() { return position; }

    public void setPosition(long position) { this.position = position; }

    public String getFlagReason() { return flagReason; }

    public LocalDate getFlagUntil() { return flagUntil; }

    public String getApprover() { return approver; }

    /** Sets (null: clears) the person's approver. */
    public void setApprover(String approver) { this.approver = approver; }

    /** Flags the person with a reason until a date, replacing any flag they had. */
    public void flag(String reason, LocalDate until) {
        this.flagReason = reason;
        this.flagUntil = until;
    }

    /** Whether the person is flagged on {@code today}: on or before the flag's until-date. */
    public boolean isFlaggedOn(LocalDate today) {
        return flagReason != null && flagUntil != null && today != null && !today.isAfter(flagUntil);
    }
}
