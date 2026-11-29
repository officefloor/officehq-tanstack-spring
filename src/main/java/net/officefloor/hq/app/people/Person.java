package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.CascadeType;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** A person on a sheet. */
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

    /** The person's place in the sheet's list, lowest first; a new person goes to the end. */
    @Column(name = "position", nullable = false)
    private long position;

    /** The grades recorded for the person, each from its date; the first applies from the beginning of time. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private List<PersonGrade> grades = new ArrayList<>();

    /** The date the person is retired from; null while not retired. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** The person's holds, over time: one in force on the sheet's today takes them out of the pools' cuts; their claims still count in every total. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    @OrderBy("id")
    private Set<PersonHold> holds = new LinkedHashSet<>();

    /** The person's past retirements, each from its from-date to the day they were unretired, oldest first. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    @OrderBy("id")
    private Set<PersonRetirement> retirements = new LinkedHashSet<>();

    /** The person's own terms in days; null: none (their grade's terms, or the sheet's, apply). */
    @Column(name = "terms")
    private Integer terms;

    /** The person's own terms recorded from a from-date, each in force until the next; before the first, {@link #terms}. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    @OrderBy("fromDate")
    private Set<PersonTerms> datedTerms = new LinkedHashSet<>();

    /** The person's contact, trimmed and lower-cased; null: none. */
    @Column(name = "contact")
    private String contact;

    /** The person's tags: trimmed, lower-cased, repeats dropped, sorted and joined by commas; empty when none. */
    @Column(name = "tags", nullable = false, length = 1000)
    private String tags = "";

    /** The sheet the person was transferred from (the last transfer that brought them here); null: none. */
    @Column(name = "origin_sheet")
    private String originSheet;

    /** The sheet's today on which the person arrived by that transfer; null: none. */
    @Column(name = "origin_on")
    private LocalDate originOn;

    /** The reason of the person's flag; null: never flagged. */
    @Column(name = "flag_reason")
    private String flagReason;

    /** The date the person's flag is in force until, inclusive; null: never flagged. */
    @Column(name = "flag_until")
    private LocalDate flagUntil;

    /** The user name who may approve or reject the person's PENDING claims as a steward may; null: none. */
    @Column(name = "approver")
    private String approver;

    /** Raised by the store on every saved change (optimistic locking). */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Person() {}

    public Person(String sheetId, String name, Grade grade) {
        this(sheetId, name, grade, 0);
    }

    public Person(String sheetId, String name, Grade grade, long position) {
        this.sheetId = sheetId;
        this.position = position;
        this.name = name;
        this.grades.add(new PersonGrade(null, grade));
    }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public String getName() { return name; }
    /** The person's place in the sheet's list, lowest first. */
    public long getPosition() { return position; }
    /** The grades recorded for the person. */
    public List<PersonGrade> getGrades() { return List.copyOf(grades); }

    /** The grade in force on {@code date}: the recorded grade with the latest from-date on or before it. */
    public Grade gradeOn(LocalDate date) {
        return grades.stream()
                .filter(g -> g.getFromDate() == null || !g.getFromDate().isAfter(date))
                .max(Comparator.comparing(PersonGrade::getFromDate, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(PersonGrade::getGrade)
                .orElseGet(() -> grades.stream()
                        .min(Comparator.comparing(PersonGrade::getFromDate, Comparator.nullsFirst(Comparator.naturalOrder())))
                        .map(PersonGrade::getGrade).orElseThrow());
    }
    public long getVersion() { return version; }
    public LocalDate getRetiredFrom() { return retiredFrom; }
    /** Whether the person has any hold, whatever its dates. */
    public boolean isHeld() { return !holds.isEmpty(); }
    /** The person's holds, in the order they were added. */
    public List<PersonHold> getHolds() { return List.copyOf(holds); }
    /** Whether a hold of the person covers {@code date}. */
    public boolean heldOn(LocalDate date) { return holds.stream().anyMatch(h -> h.covers(date)); }

    /** Whether the person is retired: a retirement date is set, whatever the date. */
    public boolean isRetired() { return retiredFrom != null; }

    /** Whether the person's retirement date is reached on {@code today} (today on or after it): their OPEN and PENDING
     *  claims then count in no live total, as a hold's would. */
    public boolean retiredOn(LocalDate today) { return retiredFrom != null && !today.isBefore(retiredFrom); }

    /** Whether a claim dated {@code date} is refused for being after the person's retirement date, or after the
     *  from-date and before the to-date of one of their past retirements. */
    public boolean retiredBefore(LocalDate date) {
        return (retiredFrom != null && date.isAfter(retiredFrom))
                || retirements.stream().anyMatch(r -> r.excludes(date));
    }

    /** The person's past retirements, oldest first. */
    public List<PersonRetirement> getRetirements() { return List.copyOf(retirements); }

    /** Unretire the person on {@code on}: they are no longer retired, and the retirement is kept as a past one from
     *  its from-date to {@code on}. */
    public void unretire(LocalDate on) {
        retirements.add(new PersonRetirement(retiredFrom, on));
        retiredFrom = null;
    }

    public void setName(String name) { this.name = name; }
    /** The person's own terms in days; null: none. */
    public Integer getTerms() { return terms; }
    public void setTerms(Integer terms) { this.terms = terms; }
    /** The person's own terms recorded from a from-date. */
    public List<PersonTerms> getDatedTerms() { return List.copyOf(datedTerms); }
    /** The person's own terms in force on {@code date}: those recorded with the latest from-date on or before it, else
     *  their undated terms; null: none (their grade's terms, or the sheet's, apply). */
    public Integer termsOn(LocalDate date) {
        PersonTerms latest = datedTerms.stream()
                .filter(t -> !t.getFromDate().isAfter(date))
                .max(Comparator.comparing(PersonTerms::getFromDate))
                .orElse(null);
        return latest == null ? terms : latest.getTerms();
    }
    /** Record the terms (null: none) from {@code from}, replacing any recorded from that same date. Whether it changed
     *  anything. */
    public boolean termsFrom(LocalDate from, Integer days) {
        for (PersonTerms t : datedTerms) {
            if (t.getFromDate().equals(from)) {
                if (java.util.Objects.equals(t.getTerms(), days)) return false;
                t.setTerms(days);
                return true;
            }
        }
        datedTerms.add(new PersonTerms(from, days));
        return true;
    }
    /** The person's contact; null: none. */
    public String getContact() { return contact; }
    /** The sheet the person was transferred from; null: they were not transferred here. */
    public String getOriginSheet() { return originSheet; }
    /** The sheet's today on which the person arrived by transfer; null: they were not transferred here. */
    public LocalDate getOriginOn() { return originOn; }
    public void setContact(String contact) { this.contact = contact; }
    /** The person's tags, sorted; empty when none. */
    public List<String> getTags() {
        return tags == null || tags.isEmpty() ? List.of() : List.of(tags.split(","));
    }
    /** Give the person {@code tags} (already normalised and sorted). */
    public void setTags(List<String> tags) { this.tags = String.join(",", tags); }
    /** Record the grade from {@code from}, replacing any grade already recorded from that same date. */
    public void gradeFrom(LocalDate from, Grade grade) {
        for (PersonGrade g : grades) {
            if (java.util.Objects.equals(g.getFromDate(), from)) {
                g.setGrade(grade);
                return;
            }
        }
        grades.add(new PersonGrade(from, grade));
    }
    /** A grade merge, retroactively: every grade record of the person on {@code from} becomes {@code into}. */
    void regrade(Grade from, Grade into) {
        for (PersonGrade g : grades) {
            if (g.getGrade() == from) g.setGrade(into);
        }
    }
    public void setRetiredFrom(LocalDate retiredFrom) { this.retiredFrom = retiredFrom; }
    /** Move the person to {@code sheetId}, keeping their grades, terms and contact; their holds are dropped. */
    void transferTo(String sheetId, long position, LocalDate on) {
        this.originSheet = this.sheetId;
        this.originOn = on;
        this.sheetId = sheetId;
        this.position = position;
        this.holds.clear();
    }
    /** Park the person, as they are merged into another, on {@link PersonMerge#PARKED_SHEET} under a placeholder name
     *  (so they are on no sheet's list); their contact and holds are dropped, as a merge drops them. */
    void park() {
        this.sheetId = PersonMerge.PARKED_SHEET;
        this.name = "~" + id;
        this.position = 0;
        this.contact = null;
        this.holds.clear();
    }
    /** Bring the person back from being parked, as their merge is undone, to {@code sheetId} as {@code name}, at
     *  {@code position}. */
    void unpark(String sheetId, String name, long position) {
        this.sheetId = sheetId;
        this.name = name;
        this.position = position;
    }
    /** Add a hold from {@code from} to {@code to} (null: open-ended). */
    public void hold(LocalDate from, LocalDate to) { holds.add(new PersonHold(from, to)); }

    /** Flag the person with {@code reason} until {@code until}, replacing any earlier flag. */
    public void flag(String reason, LocalDate until) {
        this.flagReason = reason;
        this.flagUntil = until;
    }
    /** Whether the person's flag is in force on {@code today}: today on or before its until-date. */
    public boolean flaggedOn(LocalDate today) {
        return flagReason != null && flagUntil != null && !today.isAfter(flagUntil);
    }
    /** The reason of the flag in force on {@code today}; null when none is. */
    public String flagShownOn(LocalDate today) { return flaggedOn(today) ? flagReason : null; }

    /** The user name who may approve or reject the person's PENDING claims; null: none. */
    public String getApprover() { return approver; }
    /** Name {@code user} the person's approver (null: none). */
    public void setApprover(String user) { this.approver = user; }
}
