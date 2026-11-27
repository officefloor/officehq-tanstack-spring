package net.officefloor.hq.app.person;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A person kept on a sheet, with a name and a dated grade (A, B or C): the first grade they were given
 * applies from the beginning of time, each later one from its from-date until the next.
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

    /** The first grade the person was given, in force from the beginning of time. */
    @Column(name = "grade", nullable = false)
    private String grade;

    /** The grades recorded since, by the date each is in force from. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_grade", joinColumns = @JoinColumn(name = "person_id"))
    @MapKeyColumn(name = "from_date")
    @Column(name = "grade", nullable = false)
    private Map<LocalDate, String> gradesFrom = new TreeMap<>();

    /**
     * The person's own terms in days in force from the beginning of time, or null when they have none
     * (their grade's, else the sheet's, apply).
     */
    @Column(name = "terms")
    private Integer terms;

    /** The terms recorded since, earliest from-date first; each in force from its from-date until the next. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_terms", joinColumns = @JoinColumn(name = "person_id"))
    @OrderBy("from ASC")
    private List<DatedTerms> termsFrom = new ArrayList<>();

    /** The person's contact, trimmed and lower-cased, or null when they have none. */
    @Column(name = "contact")
    private String contact;

    /** The person's tags: trimmed, lower-cased, without repeats, sorted and comma separated; null when none. */
    @Column(name = "tags")
    private String tags;

    /** The person's aliases, stored trimmed; unique (ignoring case) among the sheet's names and aliases. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_alias", joinColumns = @JoinColumn(name = "person_id"))
    @Column(name = "alias", nullable = false)
    private java.util.Set<String> aliases = new java.util.HashSet<>();

    /** The person's place in the sheet's list, lowest first (ties in the order they were added). */
    @Column(name = "position", nullable = false)
    private long position;

    /** The sheet the person was transferred from, or null when they were never transferred. */
    @Column(name = "origin_sheet")
    private String originSheet;

    /** The sheet's today when the person arrived by transfer, or null when they were never transferred. */
    @Column(name = "arrived_on")
    private LocalDate arrivedOn;

    /** The reason a steward flagged the person, or null when never flagged. */
    @Column(name = "flag_reason")
    private String flagReason;

    /** The last day (inclusive) the person's flag is in force, or null when never flagged. */
    @Column(name = "flag_until")
    private LocalDate flagUntil;

    /** The user who may approve or reject the person's PENDING claims as a steward may, or null when none. */
    @Column(name = "approver")
    private String approver;

    /** Raised on each save; a save against an older version is refused (optimistic locking). */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    /** The date the person is retired from, or null when not retired. Set means retired at once. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /**
     * The person's holds, earliest first: their open (OPEN or PENDING) claims dated within one, unless
     * bound by a statement, count in no live due figure (they still count in claimed).
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_hold", joinColumns = @JoinColumn(name = "person_id"))
    @OrderBy("from ASC, to ASC")
    private List<Hold> holds = new ArrayList<>();

    /** The person's past retirements (ended by unretiring them), earliest first. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_retirement", joinColumns = @JoinColumn(name = "person_id"))
    @OrderBy("from ASC, to ASC")
    private List<PastRetirement> pastRetirements = new ArrayList<>();

    protected Person() {
    }

    public Person(String sheetId, String name, String grade) {
        this.sheetId = sheetId;
        this.name = name;
        this.grade = grade;
    }

    public Integer getTerms() {
        return terms;
    }

    public void setTerms(Integer terms) {
        this.terms = terms;
    }

    /** The person's own terms in force on the day: the latest recorded on or before it, else the first ones. */
    public Integer termsOn(LocalDate day) {
        Integer in = terms;
        LocalDate at = null;
        if (day == null) {
            return in;
        }
        for (DatedTerms t : termsFrom) {
            if (!t.getFrom().isAfter(day) && (at == null || t.getFrom().isAfter(at))) {
                at = t.getFrom();
                in = t.getTerms();
            }
        }
        return in;
    }

    /** The terms recorded since the first ones, earliest from-date first. */
    public List<DatedTerms> getTermsFrom() {
        return termsFrom.stream().sorted(java.util.Comparator.comparing(DatedTerms::getFrom)).toList();
    }

    /**
     * Record the terms (null: none) from the date, replacing the ones recorded from that same date.
     * Returns whether that changed what is recorded.
     */
    public boolean setTermsFrom(LocalDate from, Integer terms) {
        for (int i = 0; i < termsFrom.size(); i++) {
            DatedTerms t = termsFrom.get(i);
            if (t.getFrom().equals(from)) {
                if (java.util.Objects.equals(t.getTerms(), terms)) {
                    return false;
                }
                termsFrom.set(i, new DatedTerms(from, terms));
                return true;
            }
        }
        termsFrom.add(new DatedTerms(from, terms));
        return true;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    public String getContact() {
        return contact;
    }

    public void setContact(String contact) {
        this.contact = contact;
    }

    /** The person's aliases, sorted as names are compared (ignoring case). */
    public List<String> getAliases() {
        return aliases.stream()
                .sorted(String.CASE_INSENSITIVE_ORDER.thenComparing(java.util.Comparator.naturalOrder()))
                .toList();
    }

    public void addAlias(String alias) {
        aliases.add(alias);
    }

    public Long getId() {
        return id;
    }

    public long getPosition() {
        return position;
    }

    public void setPosition(long position) {
        this.position = position;
    }

    public String getOriginSheet() {
        return originSheet;
    }

    public LocalDate getArrivedOn() {
        return arrivedOn;
    }

    public long getVersion() {
        return version;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    /** The grade in force on the day: the latest recorded on or before it, else the first one. */
    public String gradeOn(LocalDate day) {
        String in = grade;
        LocalDate at = null;
        if (day == null) {
            return in;
        }
        for (Map.Entry<LocalDate, String> e : gradesFrom.entrySet()) {
            if (!e.getKey().isAfter(day) && (at == null || e.getKey().isAfter(at))) {
                at = e.getKey();
                in = e.getValue();
            }
        }
        return in;
    }

    /** Every grade recorded, by the date it is in force from (null: the first, from the beginning of time). */
    public Map<LocalDate, String> grades() {
        Map<LocalDate, String> all = new java.util.LinkedHashMap<>();
        all.put(null, grade);
        new TreeMap<>(gradesFrom).forEach(all::put);
        return all;
    }

    /**
     * Every grade record on {@code from} (the first one and the dated ones alike) becomes {@code into}, so the
     * person has had {@code into} wherever they had {@code from}.
     */
    public void replaceGrade(String from, String into) {
        if (from.equals(grade)) {
            grade = into;
        }
        gradesFrom.replaceAll((day, g) -> from.equals(g) ? into : g);
    }

    /** Record the grade from the date, replacing the one recorded from that same date. */
    public void setGradeFrom(LocalDate from, String grade) {
        gradesFrom.put(from, grade);
    }

    public LocalDate getRetiredFrom() {
        return retiredFrom;
    }

    public void setRetiredFrom(LocalDate retiredFrom) {
        this.retiredFrom = retiredFrom;
    }

    /** Whether the person is retired: true as soon as a retirement date is set, whatever the date. */
    public boolean isRetired() {
        return retiredFrom != null;
    }

    /**
     * Whether a claim dated {@code day} is refused because it falls after the person's retirement date,
     * or after the from and before the to of a past retirement.
     */
    public boolean retiredBefore(LocalDate day) {
        return (retiredFrom != null && day.isAfter(retiredFrom))
                || pastRetirements.stream().anyMatch(r -> r.within(day));
    }

    /** End the person's retirement on {@code on}, keeping it as a past retirement. */
    public void unretire(LocalDate on) {
        pastRetirements.add(new PastRetirement(retiredFrom, on));
        retiredFrom = null;
    }

    /** The person's past retirements, earliest first. */
    public List<PastRetirement> getPastRetirements() {
        return List.copyOf(pastRetirements);
    }

    public void addPastRetirement(PastRetirement r) {
        pastRetirements.add(r);
    }

    /**
     * Whether the person's retirement date is reached on {@code today} (on or after it): from then their
     * open claims leave every live total unless a statement binds them (a hold leaves them in).
     */
    public boolean retiredOn(LocalDate today) {
        return retiredFrom != null && today != null && !today.isBefore(retiredFrom);
    }

    /** Whether the person has any hold. */
    public boolean isHeld() {
        return !holds.isEmpty();
    }

    /** Whether a hold of the person's covers the day. */
    public boolean heldOn(LocalDate day) {
        return holds.stream().anyMatch(h -> h.covers(day));
    }

    public List<Hold> getHolds() {
        return List.copyOf(holds);
    }

    public void addHold(Hold hold) {
        holds.add(hold);
    }

    /** Flag the person with a reason until a date (inclusive). */
    public void flag(String reason, LocalDate until) {
        this.flagReason = reason;
        this.flagUntil = until;
    }

    /** Whether the person's flag is in force on the day: on or before its until date. */
    public boolean flaggedOn(LocalDate day) {
        return flagReason != null && flagUntil != null && !day.isAfter(flagUntil);
    }

    /** The flag's reason while it is in force on the day, else "". */
    public String flagShownOn(LocalDate day) {
        return flaggedOn(day) ? flagReason : "";
    }

    public String getApprover() {
        return approver;
    }

    public void setApprover(String approver) {
        this.approver = approver;
    }

    /** Whether the user is the person's approver. */
    public boolean approvedBy(String user) {
        return approver != null && user != null && approver.equals(user.strip());
    }
}
