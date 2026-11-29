package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A grade retired on a sheet: it cannot be chosen any more; people already on it keep it. */
@Entity
@Table(name = "grade_retired")
public class GradeRetired {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Enumerated(EnumType.STRING)
    @Column(name = "grade", nullable = false)
    private Grade grade;

    protected GradeRetired() {}

    public GradeRetired(String sheetId, Grade grade) {
        this.sheetId = sheetId;
        this.grade = grade;
    }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public Grade getGrade() { return grade; }
}
