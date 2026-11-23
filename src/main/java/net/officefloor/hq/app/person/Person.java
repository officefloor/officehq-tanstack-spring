package net.officefloor.hq.app.person;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.claim.ClaimStatus;

/** A person on a sheet: a name and a dated grade (A, B or C). */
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

    /** The grades given later, each in force from its from-date. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_grade", joinColumns = @JoinColumn(name = "person_id"))
    private List<PersonGrade> grades = new ArrayList<>();

    /** The date the person is retired from, or null while not retired. A date set means retired at
     *  once, whatever the date; claims dated after it are refused. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** Whether the person is on hold: their open (OPEN or PENDING) claims then count in no live total. */
    @Column(name = "held", nullable = false)
    private boolean held;

    /** Bumped on every save; an edit made from an older version is refused. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Person() {
    }

    public Person(String sheetId, String name, String grade) {
        this.sheetId = sheetId;
        this.name = name;
        this.grade = grade;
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

    /** The grade in force on a day: the one with the latest from-date on or before it, else the
     *  first grade the person was given. */
    public String gradeOn(LocalDate day) {
        PersonGrade best = null;
        for (PersonGrade g : grades) {
            if (day != null && !g.getFromDate().isAfter(day)
                    && (best == null || g.getFromDate().isAfter(best.getFromDate()))) {
                best = g;
            }
        }
        return best == null ? grade : best.getGrade();
    }

    /** Every grade the person has held, earliest first: the first one (from the start, a null
     *  from-date) then each recorded later grade by its from-date. */
    public List<PersonGrade> gradeHistory() {
        List<PersonGrade> all = new ArrayList<>();
        all.add(new PersonGrade(null, grade));
        grades.stream().sorted(java.util.Comparator.comparing(PersonGrade::getFromDate)).forEach(all::add);
        return all;
    }

    /** Record a grade from a date, replacing any already recorded from that same date. */
    public void setGradeFrom(LocalDate from, String grade) {
        grades.removeIf(g -> g.getFromDate().equals(from));
        grades.add(new PersonGrade(from, grade));
    }

    public long getVersion() {
        return version;
    }

    public LocalDate getRetiredFrom() {
        return retiredFrom;
    }

    public void setRetiredFrom(LocalDate retiredFrom) {
        this.retiredFrom = retiredFrom;
    }

    public boolean isRetired() {
        return retiredFrom != null;
    }

    /** Whether a claim dated {@code date} is allowed: not after the retirement date. */
    public boolean acceptsClaimOn(LocalDate date) {
        return retiredFrom == null || !date.isAfter(retiredFrom);
    }

    public boolean isHeld() {
        return held;
    }

    public void setHeld(boolean held) {
        this.held = held;
    }

    /** Whether this person's claim in {@code status} counts toward live totals: OPEN, PENDING and
     *  SETTLED do, except that a held person's open (OPEN or PENDING) claims do not. */
    public boolean counts(ClaimStatus status) {
        return status.counts() && !(held && status.isOpen());
    }
}
