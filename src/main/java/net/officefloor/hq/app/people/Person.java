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

    /** The date the person is retired from; null while not retired. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** The person's holds: their OPEN claims dated within one count in no live total. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private Set<PersonHold> holds = new LinkedHashSet<>();

    /** Moves on with every save: an edit of an older version is refused. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Person() {
    }

    public Person(String sheetId, String name, String grade) {
        this.sheetId = sheetId;
        setName(name);
        this.grades.add(new PersonGrade(null, grade));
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
    public void recordGrade(String grade, LocalDate from) {
        grades.removeIf(g -> Objects.equals(g.getFrom(), from));
        grades.add(new PersonGrade(from, grade));
    }

    /** The person's own terms in days; null for none. */
    public Integer getTerms() {
        return terms;
    }

    public void setTerms(Integer terms) {
        this.terms = terms;
    }

    public LocalDate getRetiredFrom() {
        return retiredFrom;
    }

    /** Retired as soon as a retirement date is set, whatever the date. */
    public boolean isRetired() {
        return retiredFrom != null;
    }

    public void retireFrom(LocalDate date) {
        this.retiredFrom = date;
    }

    /** True when a claim on {@code date} is after the person's retirement date. */
    public boolean isRetiredOn(LocalDate date) {
        return retiredFrom != null && date.isAfter(retiredFrom);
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
    public void addHold(LocalDate from, LocalDate to) {
        holds.add(new PersonHold(from, to));
    }

    public long getVersion() {
        return version;
    }
}
