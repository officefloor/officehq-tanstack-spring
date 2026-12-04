package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** One grade recorded for a person, applying from its from-date (null: the beginning of time). */
@Entity
@Table(name = "person_grade")
public class PersonGrade {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "from_date")
    private LocalDate from;

    @Column(name = "grade", nullable = false)
    private String grade;

    /** The sheet's today when the grade was recorded; null when not known (it counts on every date). */
    @Column(name = "made_on")
    private LocalDate madeOn;

    protected PersonGrade() {
    }

    PersonGrade(LocalDate from, String grade, LocalDate madeOn) {
        this.from = from;
        this.grade = grade;
        this.madeOn = madeOn;
    }

    /** Whether it was recorded while the sheet's today was on or before {@code day}. */
    public boolean madeBy(LocalDate day) {
        return madeOn == null || !madeOn.isAfter(day);
    }

    /** The sheet's today when the grade was recorded; null when not known. */
    public LocalDate getMadeOn() {
        return madeOn;
    }

    public LocalDate getFrom() {
        return from;
    }

    public String getGrade() {
        return grade;
    }

    /** The record becomes {@code grade}, keeping its from-date and when it was made (a grade merge). */
    void becomes(String grade) {
        this.grade = grade;
    }

    /** True when the grade applies on {@code date}: no from-date, or one on or before it. */
    public boolean appliesOn(LocalDate date) {
        return from == null || !from.isAfter(date);
    }
}
