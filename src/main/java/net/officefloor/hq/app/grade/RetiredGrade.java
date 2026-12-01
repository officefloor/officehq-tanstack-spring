package net.officefloor.hq.app.grade;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A grade retired on a sheet: people on it keep it, but it cannot be chosen for anyone. */
@Entity
@Table(name = "retired_grade")
public class RetiredGrade {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "grade", nullable = false)
    private String grade;

    protected RetiredGrade() {
    }

    public RetiredGrade(String sheetId, String grade) {
        this.sheetId = sheetId;
        this.grade = grade;
    }

    public String getGrade() {
        return grade;
    }
}
