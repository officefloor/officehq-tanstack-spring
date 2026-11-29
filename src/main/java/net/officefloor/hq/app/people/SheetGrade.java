package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A grade a sheet added to the standard ones (A, B and C), in the order added. */
@Entity
@Table(name = "sheet_grade")
public class SheetGrade {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Convert(converter = GradeConverter.class)
    @Column(name = "grade", nullable = false)
    private Grade grade;

    protected SheetGrade() {}

    public SheetGrade(String sheetId, Grade grade) {
        this.sheetId = sheetId;
        this.grade = grade;
    }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public Grade getGrade() { return grade; }
}
