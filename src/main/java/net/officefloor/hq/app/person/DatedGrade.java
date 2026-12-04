package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

/** A grade a person holds from a date (null: from the beginning of time) until their next one. */
@Embeddable
public class DatedGrade {

    @Column(name = "from_date")
    private LocalDate from;

    @Column(name = "grade", nullable = false)
    private String grade;

    protected DatedGrade() {
    }

    public DatedGrade(LocalDate from, String grade) {
        this.from = from;
        this.grade = grade;
    }

    public LocalDate getFrom() {
        return from;
    }

    public String getGrade() {
        return grade;
    }

    void setGrade(String grade) {
        this.grade = grade;
    }

    /** Whether this grade has started by the date. */
    boolean startedBy(LocalDate date) {
        return from == null || !from.isAfter(date);
    }
}
