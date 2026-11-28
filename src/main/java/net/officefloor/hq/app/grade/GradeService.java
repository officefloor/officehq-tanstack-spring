package net.officefloor.hq.app.grade;

import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's grades (A, B and C, then those added to the sheet, in the order added) and which of them are retired. A retired grade cannot be chosen for
 * a new person or in an edit (by the form, the quick-add bar or an import); people on it keep it.
 */
@Service
public class GradeService {

    public static final List<String> GRADES = List.of("A", "B", "C");

    /** The grade a new person falls back to when the sheet's default grade is retired. */
    public static final String FALLBACK = "A";

    /** An added grade's code: one to three capital letters. */
    public static final String CODE = "[A-Z]{1,3}";

    private final RetiredGradeRepository retired;
    private final AddedGradeRepository added;
    private final SheetService sheets;
    private final Audit audit;

    public GradeService(RetiredGradeRepository retired, AddedGradeRepository added, SheetService sheets, Audit audit) {
        this.retired = retired;
        this.added = added;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's grades: A, B and C, then those added to it, in the order added. */
    @Transactional(readOnly = true)
    public List<String> grades(String sheetId) {
        List<String> all = new ArrayList<>(GRADES);
        added.findBySheetIdOrderByIdAsc(sheetId).forEach(g -> all.add(g.getGrade()));
        return all;
    }

    /** Whether the grade is one of the sheet's grades. */
    @Transactional(readOnly = true)
    public boolean exists(String sheetId, String grade) {
        return grade != null && (GRADES.contains(grade) || added.existsBySheetIdAndGrade(sheetId, grade));
    }

    /** Refuse (400) a grade that is not one of the sheet's grades. */
    @Transactional(readOnly = true)
    public void requireExists(String sheetId, String grade) {
        if (!exists(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such grade " + grade);
        }
    }

    /**
     * Add a grade to the sheet; refused (400) for a code that is not one to three capital letters, (409)
     * for one already a grade on the sheet.
     */
    @Transactional
    public void add(String sheetId, String grade, String by) {
        if (grade == null || !grade.matches(CODE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a grade is one to three capital letters");
        }
        sheets.load(sheetId);
        if (exists(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "grade " + grade + " is already a grade");
        }
        added.saveAndFlush(new AddedGrade(sheetId, grade));
        audit.change("GRADE_ADDED", sheetId, by, "grade", grade);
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

    /** Refuse (400) a grade not on the sheet, (409) a choice of a retired grade. */
    @Transactional(readOnly = true)
    public void requireChoosable(String sheetId, String grade) {
        requireExists(sheetId, grade);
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
        requireExists(sheetId, grade);
        sheets.load(sheetId);
        if (retired.existsBySheetIdAndGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "grade " + grade + " is already retired");
        }
        retired.saveAndFlush(new RetiredGrade(sheetId, grade));
        audit.change("GRADE_RETIRED", sheetId, by, "grade", grade);
    }
}
