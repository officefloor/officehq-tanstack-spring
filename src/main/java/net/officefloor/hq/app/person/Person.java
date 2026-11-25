package net.officefloor.hq.app.person;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.HashMap;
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

    /** The date the person is retired from; null when not retired. Set at all means retired. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** On hold: while held, the person's OPEN claims count in no live total. */
    @Column(name = "held", nullable = false)
    private boolean held;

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

    public LocalDate getRetiredFrom() { return retiredFrom; }

    public void setRetiredFrom(LocalDate retiredFrom) { this.retiredFrom = retiredFrom; }

    public boolean isRetired() { return retiredFrom != null; }

    public boolean isHeld() { return held; }

    public void setHeld(boolean held) { this.held = held; }

    public long getVersion() { return version; }
}
