package net.officefloor.hq.app.grade;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's grades (A, B and C) and which of them are retired. A retired grade cannot be chosen for
 * a new person or in an edit (by the form, the quick-add bar or an import); people on it keep it.
 */
@Service
public class GradeService {

    public static final List<String> GRADES = List.of("A", "B", "C");

    /** The grade a new person falls back to when the sheet's default grade is retired. */
    public static final String FALLBACK = "A";

    private final RetiredGradeRepository retired;
    private final SheetService sheets;
    private final Audit audit;

    public GradeService(RetiredGradeRepository retired, SheetService sheets, Audit audit) {
        this.retired = retired;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The grades retired on the sheet, in grade order. */
    @Transactional(readOnly = true)
    public List<String> retired(String sheetId) {
        return retired.findBySheetIdOrderByGradeAsc(sheetId).stream().map(RetiredGrade::getGrade).toList();
    }

    @Transactional(readOnly = true)
    public boolean isRetired(String sheetId, String grade) {
        return grade != null && retired.existsBySheetIdAndGrade(sheetId, grade);
    }

    /** Refuse (409) a choice of a retired grade. */
    @Transactional(readOnly = true)
    public void requireChoosable(String sheetId, String grade) {
        if (isRetired(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "grade " + grade + " is retired");
        }
    }

    /** The grade a new person gets by default: the sheet's default grade, or A when that is retired. */
    @Transactional(readOnly = true)
    public String defaultGrade(String sheetId) {
        String g = sheets.defaultGrade(sheetId);
        return isRetired(sheetId, g) ? FALLBACK : g;
    }

    /** Retire a grade; refused (400) for a grade not on the sheet, (409) for one already retired. */
    @Transactional
    public void retire(String sheetId, String grade, String by) {
        if (!GRADES.contains(grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such grade " + grade);
        }
        sheets.load(sheetId);
        if (retired.existsBySheetIdAndGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "grade " + grade + " is already retired");
        }
        retired.saveAndFlush(new RetiredGrade(sheetId, grade));
        audit.change("GRADE_RETIRED", sheetId, by, "grade", grade);
    }
}
