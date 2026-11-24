package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A grade a person was given, in force from its from-date (none: from the beginning of time) until
 *  the person's next later from-date. */
@Entity
@Table(name = "person_grade")
public class PersonGrade {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "grade", nullable = false)
    private String grade;

    @Column(name = "from_date")
    private LocalDate fromDate;

    /** The sheet's today when the grade was last recorded; null: counts on every date. */
    @Column(name = "recorded_on")
    private LocalDate recordedOn;

    protected PersonGrade() {}

    PersonGrade(String grade, LocalDate fromDate, LocalDate recordedOn) {
        this.grade = grade;
        this.fromDate = fromDate;
        this.recordedOn = recordedOn;
    }

    public LocalDate getRecordedOn() { return recordedOn; }

    void setRecordedOn(LocalDate recordedOn) { this.recordedOn = recordedOn; }

    /** Whether the grade had been recorded by the end of the date. */
    boolean recordedBy(LocalDate date) { return recordedOn == null || !recordedOn.isAfter(date); }

    public String getGrade() { return grade; }

    void setGrade(String grade) { this.grade = grade; }

    /** The date the grade applies from; null: from the beginning of time. */
    public LocalDate getFromDate() { return fromDate; }
}
