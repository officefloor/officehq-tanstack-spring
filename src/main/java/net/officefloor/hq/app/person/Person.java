package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import jakarta.persistence.CascadeType;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimStatus;

/** A person kept on a sheet: a name and a grade (A, B or C), dated. */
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

    /** The grades the person was given, each from its from-date; the first has none. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private List<PersonGrade> grades = new ArrayList<>();

    /** The person's own terms in days; null when they have none. A claim created for them is then
     *  due by its date plus these, ahead of their grade's and the sheet's terms. */
    @Column(name = "terms")
    private Integer terms;

    /** Raised on every save; an edit made from an older version is refused. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    /** The date the person is retired from; null when not retired. Set means retired at once. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** The person's holds: while one covers a claim's date, their OPEN claims not bound by a
     *  statement count in no live total. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private Set<PersonHold> holds = new HashSet<>();

    protected Person() {}

    public Person(String sheetId, String name, String grade) {
        this.sheetId = sheetId;
        this.name = name;
        this.grades.add(new PersonGrade(grade, null));
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public String getName() { return name; }

    public void setName(String name) { this.name = name; }

    public long getVersion() { return version; }

    /** The grades the person was given, the one with no from-date first, then by from-date. */
    public List<PersonGrade> getGrades() {
        return grades.stream().sorted(Comparator.comparing(PersonGrade::getFromDate,
                Comparator.nullsFirst(Comparator.naturalOrder()))).toList();
    }

    /** The grade in force on the date: the one with the latest from-date on or before it (the first
     *  grade, with no from-date, applies from the beginning of time). */
    public String gradeOn(LocalDate date) {
        PersonGrade best = null;
        for (PersonGrade g : getGrades()) {
            if (g.getFromDate() == null || !g.getFromDate().isAfter(date)) {
                best = g;
            }
        }
        return best == null ? null : best.getGrade();
    }

    /** Records the grade from the date, replacing the one recorded for that same from-date. */
    public void setGradeFrom(String grade, LocalDate from) {
        for (PersonGrade g : grades) {
            if (Objects.equals(g.getFromDate(), from)) {
                g.setGrade(grade);
                return;
            }
        }
        grades.add(new PersonGrade(grade, from));
    }

    public Integer getTerms() { return terms; }

    public void setTerms(Integer terms) { this.terms = terms; }

    public LocalDate getRetiredFrom() { return retiredFrom; }

    public void setRetiredFrom(LocalDate retiredFrom) { this.retiredFrom = retiredFrom; }

    /** Whether the person has any hold, whatever its dates. */
    public boolean isHeld() { return !holds.isEmpty(); }

    /** The person's holds, by from-date then as added. */
    public List<PersonHold> getHolds() {
        return holds.stream().sorted(Comparator.comparing(PersonHold::getFromDate)
                .thenComparing(PersonHold::getId, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }

    /** Adds a hold from the date to the date (null: no end). */
    public void addHold(LocalDate from, LocalDate to) {
        holds.add(new PersonHold(from, to));
    }

    /** Whether a hold covers the date. */
    public boolean isHeldOn(LocalDate date) {
        return holds.stream().anyMatch(h -> h.covers(date));
    }

    /** Whether the claim counts toward the person's live totals on the sheet's today: a counting
     *  status, except an OPEN (or PENDING) claim not bound by a statement that is dated within one of
     *  their holds, or whose person's retirement date the sheet's today has reached. */
    public boolean countsLive(Claim claim, LocalDate today) {
        ClaimStatus status = claim.getStatus();
        if (!status.counts()) {
            return false;
        }
        return !isHeld(claim, today);
    }

    /** Whether a hold or the person's retirement takes the claim out of the live totals on the
     *  sheet's today: an OPEN or PENDING claim not bound by a statement, dated within one of their
     *  holds or with the sheet's today on or after their retirement date. */
    public boolean isHeld(Claim claim, LocalDate today) {
        ClaimStatus status = claim.getStatus();
        boolean bound = claim.isStated() && status != ClaimStatus.PENDING;
        return status.isOpen() && !bound && (isHeldOn(claim.getDate()) || hasRetiredBy(today));
    }

    /** Whether the sheet's today has reached the person's retirement date. */
    public boolean hasRetiredBy(LocalDate today) {
        return retiredFrom != null && today != null && !today.isBefore(retiredFrom);
    }

    public boolean isRetired() { return retiredFrom != null; }

    /** Whether a claim on this date is refused: the person is retired from an earlier date. */
    public boolean isRetiredOn(LocalDate date) { return retiredFrom != null && date.isAfter(retiredFrom); }
}
