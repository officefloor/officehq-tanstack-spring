package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A grade recorded for a person, in force from its from-date (null: from the beginning of time). */
@Entity
@Table(name = "person_grade")
public class PersonGrade {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "from_date")
    private LocalDate fromDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "grade", nullable = false)
    private Grade grade;

    protected PersonGrade() {}

    PersonGrade(LocalDate fromDate, Grade grade) {
        this.fromDate = fromDate;
        this.grade = grade;
    }

    public Long getId() { return id; }
    public LocalDate getFromDate() { return fromDate; }
    public Grade getGrade() { return grade; }

    void setGrade(Grade grade) { this.grade = grade; }
}
