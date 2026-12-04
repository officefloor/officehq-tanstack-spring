package net.officefloor.hq.app.people;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Objects;
import java.util.Locale;

/**
 * A person on a sheet: a name and a dated grade (A, B or C): each grade recorded applies from its
 * from-date, the first from the beginning of time.
 */
@Entity
@Table(name = "person")
@org.hibernate.annotations.SQLRestriction("merged_into is null")
public class Person {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "name", nullable = false)
    private String name;

    /** The name as compared for uniqueness on the sheet: see {@link #keyOf(String)}. */
    @Column(name = "name_key", nullable = false)
    private String nameKey;

    /** The grades recorded for the person, each applying from its from-date. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private List<PersonGrade> grades = new ArrayList<>();

    /** The person's own terms in days; null when they have none (their grade's or the sheet's apply). */
    @Column(name = "terms")
    private Integer terms;

    /** The person's own terms recorded from a from-date, each applying until the next one. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private Set<PersonTerms> datedTerms = new LinkedHashSet<>();

    /** The person's contact: without surrounding spaces, lower-cased; null for none. */
    @Column(name = "contact")
    private String contact;

    /** The person's tags: trimmed, lower-cased, no repeats, sorted, comma separated; null when none. */
    @Column(name = "tags")
    private String tags;

    /** The date the person is retired from; null while not retired. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** The sheet's today when the person was added; null when not known. */
    @Column(name = "added_on")
    private LocalDate addedOn;

    /** The sheet the person came from by a transfer; null for anyone not transferred. */
    @Column(name = "origin_sheet_id")
    private String originSheetId;

    /** The sheet's today when the retirement date was last set; null when not known or not retired. */
    @Column(name = "retired_on")
    private LocalDate retiredOn;

    /** The person's holds: while one is in force on the sheet's today they get no cut in the pools (their claims still count in every total). */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private Set<PersonHold> holds = new LinkedHashSet<>();

    /** The reason the person is flagged; null when never flagged. */
    @Column(name = "flag_reason")
    @org.hibernate.annotations.OptimisticLock(excluded = true)
    private String flagReason;

    /** The last day (inclusive) the flag is in force; null when never flagged. */
    @Column(name = "flag_until")
    @org.hibernate.annotations.OptimisticLock(excluded = true)
    private LocalDate flagUntil;

    /** The user who may approve or reject the person's PENDING claims as a steward may; null for none. */
    @Column(name = "approver")
    @org.hibernate.annotations.OptimisticLock(excluded = true)
    private String approver;

    /** The person's past retirements, each ended by unretiring them. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private Set<PersonRetirement> pastRetirements = new LinkedHashSet<>();

    /** The SNAPSHOT lines written for the person, one per change of the sheet's today. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    @org.hibernate.annotations.OptimisticLock(excluded = true)
    private Set<PersonSnapshot> snapshots = new LinkedHashSet<>();

    /** The person's place in the sheet's list: the list is by position (ties by id). */
    @Column(name = "position", nullable = false)
    private long position;

    /** Moves on with every save: an edit of an older version is refused. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    /** The person they were merged into; null while on the list (a merged person is kept off it). */
    @Column(name = "merged_into")
    private Long mergedInto;

    protected Person() {
    }

    /**
     * Takes the person off the list as merged into {@code intoId}: their holds and contact are
     * dropped, and their name no longer holds its place on the sheet (their name key is freed).
     */
    public void mergedInto(Long intoId) {
        this.mergedInto = intoId;
        this.holds.clear();
        this.contact = null;
        this.nameKey = "\tmerged:" + id; // no kept name starts with a space
    }

    /** A person added on the sheet's {@code today}. */
    public Person(String sheetId, String name, String grade, LocalDate today) {
        this.sheetId = sheetId;
        setName(name);
        this.addedOn = today;
        this.grades.add(new PersonGrade(null, grade, today));
    }

    /**
     * The person as they arrive on another sheet by a transfer, added there on its {@code today}:
     * their name, every grade they were given (with its from-date), their terms and contact.
     */
    public Person arrivingOn(String otherSheetId, LocalDate today) {
        Person arrived = new Person();
        arrived.sheetId = otherSheetId;
        arrived.originSheetId = sheetId;
        arrived.setName(name);
        arrived.addedOn = today;
        for (PersonGrade g : grades) {
            arrived.grades.add(new PersonGrade(g.getFrom(), g.getGrade(), g.getMadeOn()));
        }
        arrived.terms = terms;
        for (PersonTerms t : datedTerms) {
            arrived.datedTerms.add(new PersonTerms(t.getFrom(), t.getTerms()));
        }
        arrived.contact = contact;
        arrived.tags = tags;
        return arrived;
    }

    /** The sheet the person came from by a transfer; null for anyone not transferred. */
    public String getOriginSheetId() {
        return originSheetId;
    }

    /** The sheet's today when the person was added; null when not known. */
    public LocalDate getAddedOn() {
        return addedOn;
    }

    /** Whether the person had been added by the end of {@code day} (always, when not known). */
    public boolean addedBy(LocalDate day) {
        return addedOn == null || !addedOn.isAfter(day);
    }

    /** A name as kept: without the spaces before and after it. */
    public static String clean(String name) {
        return name.strip();
    }

    /** A name as compared for uniqueness: kept form, without regard to case. */
    public static String keyOf(String name) {
        return clean(name).toLowerCase(Locale.ROOT);
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getName() {
        return name;
    }

    public String getNameKey() {
        return nameKey;
    }

    /** Keeps the name without its surrounding spaces, and its comparison key with it. */
    public void setName(String name) {
        this.name = clean(name);
        this.nameKey = keyOf(name);
    }

    /**
     * The grade in force on {@code date}: the one recorded with the latest from-date on or before
     * it, the first grade applying from the beginning of time.
     */
    public String gradeOn(LocalDate date) {
        return grades.stream()
                .filter(g -> g.appliesOn(date))
                .max(Comparator.comparing(PersonGrade::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(PersonGrade::getGrade)
                .orElse(null);
    }

    /** The grades recorded for the person. */
    public List<PersonGrade> getGrades() {
        return List.copyOf(grades);
    }

    /**
     * Records the grade from {@code from}, keeping the grades already recorded except one with the
     * same from-date, which it replaces.
     */
    public void recordGrade(String grade, LocalDate from, LocalDate today) {
        grades.removeIf(g -> Objects.equals(g.getFrom(), from));
        grades.add(new PersonGrade(from, grade, today));
    }

    /**
     * A grade merge: every grade record on {@code from} becomes {@code into}, whatever its date.
     * Returns whether any record changed.
     */
    public boolean mergeGrade(String from, String into) {
        boolean changed = false;
        for (PersonGrade g : grades) {
            if (from.equals(g.getGrade())) {
                g.becomes(into);
                changed = true;
            }
        }
        return changed;
    }

    /**
     * The grade in force on {@code date} as the grades stood at the end of {@code day}: as
     * {@link #gradeOn}, of those recorded by then (the first grade when none is).
     */
    public String gradeOn(LocalDate date, LocalDate day) {
        return grades.stream()
                .filter(g -> g.appliesOn(date) && (g.getFrom() == null || g.madeBy(day)))
                .max(Comparator.comparing(PersonGrade::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(PersonGrade::getGrade)
                .orElse(null);
    }

    /** The person's own terms in days; null for none. */
    public Integer getTerms() {
        return terms;
    }

    /** Records the terms from the beginning of time (null: none), keeping those dated later. */
    public void setTerms(Integer terms) {
        this.terms = terms;
    }

    /**
     * Records the terms (null: none) from {@code from}, keeping those already recorded except one
     * with the same from-date, which it replaces.
     */
    public void recordTerms(Integer terms, LocalDate from) {
        datedTerms.removeIf(t -> t.getFrom().equals(from));
        datedTerms.add(new PersonTerms(from, terms));
    }

    /**
     * The person's own terms in force on {@code date}: those recorded with the latest from-date on
     * or before it, else those from the beginning of time; null for none.
     */
    public Integer termsOn(LocalDate date) {
        // a dated entry of none (null terms) is in force too, over those from the beginning of time
        PersonTerms inForce = datedTerms.stream()
                .filter(t -> t.appliesOn(date))
                .max(Comparator.comparing(PersonTerms::getFrom))
                .orElse(null);
        return inForce != null ? inForce.getTerms() : terms;
    }

    /** The person's tags, sorted; empty when none. */
    public List<String> getTags() {
        return tags == null || tags.isEmpty() ? List.of() : List.of(tags.split(","));
    }

    /** Keeps the tags as {@link #tagsOf(String)} gives them. */
    public void setTags(List<String> tags) {
        this.tags = tags == null || tags.isEmpty() ? null : String.join(",", tags);
    }

    /** Tags given comma separated: each trimmed and lower-cased, blanks and repeats dropped, sorted. */
    public static List<String> tagsOf(String text) {
        if (text == null) {
            return List.of();
        }
        return java.util.Arrays.stream(text.split(","))
                .map(t -> t.strip().toLowerCase(Locale.ROOT))
                .filter(t -> !t.isEmpty())
                .distinct().sorted().toList();
    }

    /** The person's contact; null for none. */
    public String getContact() {
        return contact;
    }

    /** Keeps the contact as {@link #contactOf(String)} gives it. */
    public void setContact(String contact) {
        this.contact = contactOf(contact);
    }

    /** A contact as kept: without surrounding spaces and lower-cased; null when blank (none). */
    public static String contactOf(String contact) {
        if (contact == null) {
            return null;
        }
        String c = contact.strip().toLowerCase(Locale.ROOT);
        return c.isEmpty() ? null : c;
    }

    public LocalDate getRetiredFrom() {
        return retiredFrom;
    }

    /** Retired as soon as a retirement date is set, whatever the date. */
    public boolean isRetired() {
        return retiredFrom != null;
    }

    /** Retires the person from {@code date}, set on the sheet's {@code today}. */
    public void retireFrom(LocalDate date, LocalDate today) {
        this.retiredFrom = date;
        this.retiredOn = today;
    }

    /**
     * Whether the person's retirement date is reached on {@code day} as things stood at its end:
     * the retirement was set by then and its date is on or before the day.
     */
    public boolean isRetirementReachedAsOf(LocalDate day) {
        return (retiredFrom != null && (retiredOn == null || !retiredOn.isAfter(day)) && !day.isBefore(retiredFrom))
                || pastRetirements.stream().anyMatch(r -> r.reachedAsOf(day));
    }

    /**
     * Unretires the person on the sheet's {@code today}: they are no longer retired, and the
     * retirement is kept as a past one from its date to {@code today}.
     */
    public void unretire(LocalDate today) {
        pastRetirements.add(new PersonRetirement(retiredFrom, today, retiredOn, today));
        this.retiredFrom = null;
        this.retiredOn = null;
    }

    /** Records a SNAPSHOT for the person: their due-total as shown on the day being left. */
    public void addSnapshot(LocalDate day, String dueTotal) {
        snapshots.add(new PersonSnapshot(day, dueTotal));
    }

    /** The SNAPSHOTs written for the person, oldest first. */
    public List<PersonSnapshot> getSnapshots() {
        return snapshots.stream()
                .sorted(Comparator.comparing(PersonSnapshot::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    /** The person's past retirements, by from-date (then to-date). */
    public List<PersonRetirement> getPastRetirements() {
        return pastRetirements.stream()
                .sorted(Comparator.comparing(PersonRetirement::getFrom).thenComparing(PersonRetirement::getTo)
                        .thenComparing(PersonRetirement::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    /** Whether one of the holds added by the end of {@code day} covers {@code date}. */
    public boolean isHeldOn(LocalDate date, LocalDate day) {
        return holds.stream().anyMatch(h -> h.madeBy(day) && h.covers(date));
    }

    /**
     * True when a claim on {@code date} is after the person's retirement date, or after the from
     * and before the to of one of their past retirements.
     */
    public boolean isRetiredOn(LocalDate date) {
        return (retiredFrom != null && date.isAfter(retiredFrom))
                || pastRetirements.stream().anyMatch(r -> r.excludes(date));
    }

    /** The retirement a claim on {@code date} falls after (see {@link #isRetiredOn}); null for none. */
    public LocalDate retirementBefore(LocalDate date) {
        if (retiredFrom != null && date.isAfter(retiredFrom)) {
            return retiredFrom;
        }
        return pastRetirements.stream().filter(r -> r.excludes(date)).map(PersonRetirement::getFrom)
                .findFirst().orElse(null);
    }

    /**
     * Whether the person's retirement date is reached on the sheet's {@code today} (today on or after
     * it): from then their OPEN and PENDING claims, unbound by a statement, count in no live total.
     */
    public boolean isRetirementReachedOn(LocalDate today) {
        return retiredFrom != null && today != null && !today.isBefore(retiredFrom);
    }

    /** Whether the person has any hold, whatever its dates. */
    public boolean isHeld() {
        return !holds.isEmpty();
    }

    /** Whether one of the person's holds covers {@code date}. */
    public boolean isHeldOn(LocalDate date) {
        return holds.stream().anyMatch(h -> h.covers(date));
    }

    /** The person's holds, by from-date (then to-date, open ended last). */
    public List<PersonHold> getHolds() {
        return holds.stream()
                .sorted(Comparator.comparing(PersonHold::getFrom)
                        .thenComparing(PersonHold::getTo, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    /** Adds a hold from {@code from} to {@code to} (null: open ended). */
    public void addHold(LocalDate from, LocalDate to, LocalDate today) {
        holds.add(new PersonHold(from, to, today));
    }

    public long getPosition() {
        return position;
    }

    public void setPosition(long position) {
        this.position = position;
    }

    /** Flags the person with {@code reason} until {@code until} (inclusive), replacing any flag. */
    public void flag(String reason, LocalDate until) {
        this.flagReason = reason;
        this.flagUntil = until;
    }

    /** Whether the person's flag is in force on {@code day}: on or before its until-date. */
    public boolean isFlaggedOn(LocalDate day) {
        return flagReason != null && flagUntil != null && day != null && !day.isAfter(flagUntil);
    }

    /** The flag's reason while it is in force on {@code day}; null otherwise. */
    public String flagReasonOn(LocalDate day) {
        return isFlaggedOn(day) ? flagReason : null;
    }

    /** The user who may approve or reject the person's PENDING claims; null for none. */
    public String getApprover() {
        return approver;
    }

    public void setApprover(String approver) {
        this.approver = approver;
    }

    public long getVersion() {
        return version;
    }
}
