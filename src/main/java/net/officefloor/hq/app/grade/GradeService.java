package net.officefloor.hq.app.grade;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's grades (A, B and C) and which of them are retired. */
@Service
public class GradeService {

    /** Every grade. */
    public static final List<String> GRADES = List.of("A", "B", "C");

    private final RetiredGradeRepository retired;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;

    public GradeService(RetiredGradeRepository retired, SheetService sheets, ViewerGuard viewers, Audit audit) {
        this.retired = retired;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** The sheet's retired grades, A to C. */
    @Transactional(readOnly = true)
    public List<String> retired(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return retired.findBySheetIdOrderByGradeAsc(sheetId).stream().map(RetiredGrade::getGrade).toList();
    }

    @Transactional(readOnly = true)
    public boolean isRetired(String sheetId, String grade) {
        return grade != null && retired.existsBySheetIdAndGrade(sheetId, grade);
    }

    /** Refuses a retired grade chosen for a person. */
    @Transactional(readOnly = true)
    public void requireChoosable(String sheetId, String grade) {
        if (isRetired(sheetId, grade)) {
            throw new GradeRetiredException(sheetId, grade);
        }
    }

    /** The given default grade, or A when it is retired. */
    @Transactional(readOnly = true)
    public String choosableDefault(String sheetId, String defaultGrade) {
        return isRetired(sheetId, defaultGrade) ? AccessService.DEFAULT_GRADE : defaultGrade;
    }

    /** Retire a grade; one not of A, B or C, or already retired, is refused. */
    @Transactional
    public String retire(String sheetId, String user, String grade) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        String g = grade == null ? "" : grade.trim().toUpperCase();
        if (!GRADES.contains(g)) {
            throw new InvalidGradeRetirementException("Not a grade of A, B or C: " + grade);
        }
        if (retired.existsBySheetIdAndGrade(sheetId, g)) {
            throw new InvalidGradeRetirementException("Grade " + g + " is already retired");
        }
        try {
            retired.saveAndFlush(new RetiredGrade(sheetId, g));
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidGradeRetirementException("Grade " + g + " is already retired");
        }
        audit.change("GRADE_RETIRED", sheetId, user, "grade=" + g);
        return g;
    }
}
