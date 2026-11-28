package net.officefloor.hq.app.person;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * A person on a sheet: a name and their grades (A, B or C), each from a from-date; the first grade
 * they were given applies from the beginning of time.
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

    @OneToMany(fetch = FetchType.EAGER, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "person_id", nullable = false)
    private List<PersonGrade> grades = new ArrayList<>();

    /** The person's own terms (days) from the beginning of time; none: their grade's, else the sheet's. */
    @Column(name = "terms")
    private Integer terms;

    /** The person's own terms recorded from a from-date, each in force until the next one. */
    @OneToMany(fetch = FetchType.EAGER, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "person_id", nullable = false)
    @Fetch(FetchMode.SUBSELECT)
    @OrderBy("fromDate")
    private List<PersonTerms> datedTerms = new ArrayList<>();

    /** The person's contact (trimmed, lower-cased); none: no contact. Unique on the sheet. */
    @Column(name = "contact")
    private String contact;

    /** The person's tags: lower-case, sorted, comma separated (none: no tags). */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The date the person is retired from; set means retired, whatever the date. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** The person's holds: while one is in force on the sheet's today they get no cut in the pools (their claims still count in every total). */
    @OneToMany(fetch = FetchType.EAGER, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "person_id", nullable = false)
    @Fetch(FetchMode.SUBSELECT)
    @OrderBy("id")
    private List<PersonHold> holds = new ArrayList<>();

    /** The reason of a steward's flag on the person; none: never flagged. */
    @Column(name = "flag_reason", length = 200)
    private String flagReason;

    /** The last day (inclusive) the person's flag is in force. */
    @Column(name = "flag_until")
    private LocalDate flagUntil;

    /** The user who may approve or reject the person's PENDING claims as a steward may; none: no approver. */
    @Column(name = "approver", length = 100)
    private String approver;

    /** The person's past retirements, each from its from-date to the day they were unretired. */
    @OneToMany(fetch = FetchType.EAGER, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "person_id", nullable = false)
    @Fetch(FetchMode.SUBSELECT)
    @OrderBy("id")
    private List<PersonRetirement> pastRetirements = new ArrayList<>();

    /** The person's aliases: other names they go by, in the order they were added. */
    @OneToMany(fetch = FetchType.EAGER, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "person_id", nullable = false)
    @Fetch(FetchMode.SUBSELECT)
    @OrderBy("id")
    private List<PersonAlias> aliases = new ArrayList<>();

    /** The person's place in the sheet's list: people are listed by position, lowest first. */
    @Column(name = "list_position", nullable = false)
    private long position;

    /** The sheet the person was transferred from; none: added on this sheet. */
    @Column(name = "origin_sheet")
    private String originSheet;

    /** The sheet's today when the person arrived here by a transfer; none: did not arrive by one. */
    @Column(name = "arrived_on")
    private LocalDate arrivedOn;

    /** Raised on every save; an edit made from an older version is refused. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Person() {
    }

    public Person(String sheetId, String name, String grade) {
        this.sheetId = sheetId;
        this.name = name;
        this.grades.add(new PersonGrade(grade, null));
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

    public void setName(String name) {
        this.name = name;
    }

    public long getPosition() {
        return position;
    }

    public void setPosition(long position) {
        this.position = position;
    }

    public long getVersion() {
        return version;
    }

    /** The person's grades, earliest from-date first (the one from the beginning of time first). */
    public List<PersonGrade> getGrades() {
        return grades.stream().sorted(BY_FROM).toList();
    }

    /** The grade in force on a date: the one with the latest from-date on or before it. */
    public String gradeOn(LocalDate on) {
        return grades.stream().filter(g -> on == null ? g.getFromDate() == null : g.appliesOn(on))
                .max(BY_FROM).map(PersonGrade::getGrade).orElse(null);
    }

    /** Give the person a grade from a date, replacing any grade they had from that very date. */
    public void setGradeFrom(String grade, LocalDate from) {
        for (PersonGrade g : grades) {
            if (Objects.equals(g.getFromDate(), from)) {
                g.setGrade(grade);
                return;
            }
        }
        grades.add(new PersonGrade(grade, from));
    }

    /**
     * Rewrite every grade record of {@code from} to {@code into}, whatever its from-date; returns
     * whether any changed.
     */
    public boolean regrade(String from, String into) {
        boolean changed = false;
        for (PersonGrade g : grades) {
            if (from.equals(g.getGrade())) {
                g.setGrade(into);
                changed = true;
            }
        }
        return changed;
    }

    private static final Comparator<PersonGrade> BY_FROM = Comparator.comparing(PersonGrade::getFromDate,
            Comparator.nullsFirst(Comparator.naturalOrder()));

    /** The person's own terms from the beginning of time (none: their grade's, else the sheet's). */
    public Integer getTerms() {
        return terms;
    }

    /** The person's own terms recorded from a from-date, earliest first. */
    public List<PersonTerms> getDatedTerms() {
        return datedTerms.stream().sorted(Comparator.comparing(PersonTerms::getFromDate)).toList();
    }

    /**
     * The person's own terms in force on a date: those with the latest from-date on or before it, else
     * those from the beginning of time; null: none (their grade's, else the sheet's apply).
     */
    public Integer termsOn(LocalDate on) {
        if (on != null) {
            PersonTerms best = null;
            for (PersonTerms t : datedTerms) {
                if (!t.getFromDate().isAfter(on) && (best == null || t.getFromDate().isAfter(best.getFromDate()))) {
                    best = t;
                }
            }
            if (best != null) {
                return best.getTerms();
            }
        }
        return terms;
    }

    /**
     * Record the person's own terms (none: cleared) from a date, replacing any recorded from that very
     * date. Whether anything changed.
     */
    public boolean setTermsFrom(Integer terms, LocalDate from) {
        for (PersonTerms t : datedTerms) {
            if (t.getFromDate().equals(from)) {
                if (Objects.equals(t.getTerms(), terms)) {
                    return false;
                }
                t.setTerms(terms);
                return true;
            }
        }
        datedTerms.add(new PersonTerms(terms, from));
        return true;
    }

    public void setTerms(Integer terms) {
        this.terms = terms;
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

    public LocalDate getRetiredFrom() {
        return retiredFrom;
    }

    public void setRetiredFrom(LocalDate retiredFrom) {
        this.retiredFrom = retiredFrom;
    }

    /** Whether the person has any hold. */
    public boolean isHeld() {
        return !holds.isEmpty();
    }

    /** The person's holds, in the order they were made. */
    public List<PersonHold> getHolds() {
        return List.copyOf(holds);
    }

    /** Whether a date falls within any of the person's holds. */
    public boolean heldOn(LocalDate on) {
        return holds.stream().anyMatch(h -> h.covers(on));
    }

    /** Put the person on hold from a date to an optional to-date. */
    public void addHold(LocalDate from, LocalDate to) {
        holds.add(new PersonHold(from, to));
    }

    public String getFlagReason() {
        return flagReason;
    }

    public LocalDate getFlagUntil() {
        return flagUntil;
    }

    /** Flag the person with a reason until a date (inclusive), replacing any flag they had. */
    public void flag(String reason, LocalDate until) {
        this.flagReason = reason;
        this.flagUntil = until;
    }

    public String getApprover() {
        return approver;
    }

    /** Name the user who may approve or reject the person's PENDING claims; blank clears it. */
    public void setApprover(String approver) {
        this.approver = approver == null || approver.isBlank() ? null : approver.trim();
    }

    /** Whether the user is the person's approver. */
    public boolean isApprover(String user) {
        return approver != null && approver.equals(user);
    }

    /** Whether the person's flag is in force on a date: on or before its until-date. */
    public boolean flaggedOn(LocalDate on) {
        return flagReason != null && flagUntil != null && on != null && !on.isAfter(flagUntil);
    }

    /** The reason of the flag in force on a date; empty when none is. */
    public String flagShownOn(LocalDate on) {
        return flaggedOn(on) ? flagReason : "";
    }

    public boolean isRetired() {
        return retiredFrom != null;
    }

    /** Whether the person's retirement date is reached on {@code today} (today on or after it). */
    public boolean retiredOn(LocalDate today) {
        return retiredFrom != null && today != null && !today.isBefore(retiredFrom);
    }

    /** The person's past retirements, in the order they were ended. */
    public List<PersonRetirement> getPastRetirements() {
        return List.copyOf(pastRetirements);
    }

    /** End the person's retirement on a date: kept as a past retirement, and they are no longer retired. */
    public void unretire(LocalDate on) {
        pastRetirements.add(new PersonRetirement(retiredFrom, on));
        retiredFrom = null;
    }

    /** Whether a date falls after the from-date and before the to-date of a past retirement. */
    public boolean inPastRetirement(LocalDate on) {
        return pastRetirements.stream().anyMatch(r -> r.within(on));
    }

    /** The person's aliases, sorted as names are compared (without regard to case). */
    public List<String> getAliases() {
        return aliases.stream().map(PersonAlias::getAlias)
                .sorted(Comparator.comparing((String a) -> a.toLowerCase(java.util.Locale.ROOT))
                        .thenComparing(Comparator.naturalOrder()))
                .toList();
    }

    /**
     * A copy of the person for another sheet: every grade they were given (with its from-date), their
     * terms, contact and aliases; not their holds, nor any retirement.
     */
    public Person copyTo(String sheetId) {
        Person p = new Person();
        p.sheetId = sheetId;
        p.originSheet = this.sheetId;
        p.name = name;
        for (PersonGrade g : getGrades()) {
            p.grades.add(new PersonGrade(g.getGrade(), g.getFromDate()));
        }
        p.terms = terms;
        for (PersonTerms t : getDatedTerms()) {
            p.datedTerms.add(new PersonTerms(t.getTerms(), t.getFromDate()));
        }
        p.contact = contact;
        p.tags = tags;
        for (PersonAlias a : aliases) {
            p.aliases.add(new PersonAlias(a.getAlias()));
        }
        return p;
    }

    /**
     * A clone of the person for a cloned sheet: everything {@link #copyTo} carries, with their place in
     * the list, their origin, their holds, their retirement and their past retirements.
     */
    public Person cloneTo(String sheetId) {
        Person p = copyTo(sheetId);
        p.originSheet = originSheet;
        p.arrivedOn = arrivedOn;
        p.position = position;
        p.retiredFrom = retiredFrom;
        p.flagReason = flagReason;
        p.flagUntil = flagUntil;
        p.approver = approver;
        for (PersonHold h : holds) {
            p.holds.add(new PersonHold(h.getFromDate(), h.getToDate()));
        }
        for (PersonRetirement r : pastRetirements) {
            p.pastRetirements.add(new PersonRetirement(r.getFromDate(), r.getToDate()));
        }
        return p;
    }

    /** The sheet the person was transferred from; null for anyone added on this sheet. */
    public String getOriginSheet() {
        return originSheet;
    }

    /** Give the person another name they go by. */
    public void addAlias(String alias) {
        aliases.add(new PersonAlias(alias));
    }

    /** The ids of the person's alias records, in the order they were added. */
    public List<Long> getAliasIds() {
        return aliases.stream().map(PersonAlias::getId).toList();
    }

    /** Remove the alias records with these ids (those a merge gave the person, when it is undone). */
    public void removeAliases(java.util.Collection<Long> ids) {
        aliases.removeIf(a -> a.getId() != null && ids.contains(a.getId()));
    }

    /** The sheet's today when the person arrived here by a transfer; null if they did not arrive by one. */
    public LocalDate getArrivedOn() {
        return arrivedOn;
    }

    public void setArrivedOn(LocalDate arrivedOn) {
        this.arrivedOn = arrivedOn;
    }
}
