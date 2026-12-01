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

    protected PersonGrade() {
    }

    PersonGrade(LocalDate from, String grade) {
        this.from = from;
        this.grade = grade;
    }

    public LocalDate getFrom() {
        return from;
    }

    public String getGrade() {
        return grade;
    }

    /** True when the grade applies on {@code date}: no from-date, or one on or before it. */
    public boolean appliesOn(LocalDate date) {
        return from == null || !from.isAfter(date);
    }
}
