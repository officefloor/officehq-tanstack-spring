package net.officefloor.hq.app.grade;

import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's grades (A, B and C, then those added to the sheet) and which of them are retired. */
@Service
public class GradeService {

    /** The grades every sheet has. */
    public static final List<String> GRADES = List.of("A", "B", "C");

    /** The form of a grade's code: one to three capital letters. */
    public static final String CODE = "[A-Z]{1,3}";

    private final RetiredGradeRepository retired;
    private final SheetGradeRepository added;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;

    public GradeService(RetiredGradeRepository retired, SheetGradeRepository added, SheetService sheets,
            ViewerGuard viewers, Audit audit) {
        this.retired = retired;
        this.added = added;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** The sheet's grades: A, B and C, then those added to it in the order they were added. */
    @Transactional(readOnly = true)
    public List<String> grades(String sheetId) {
        List<String> all = new ArrayList<>(GRADES);
        added.findBySheetIdOrderByIdAsc(sheetId).forEach(g -> all.add(g.getGrade()));
        return all;
    }

    /** Whether a grade is one of the sheet's grades. */
    @Transactional(readOnly = true)
    public boolean isGrade(String sheetId, String grade) {
        return grade != null && (GRADES.contains(grade) || added.existsBySheetIdAndGrade(sheetId, grade));
    }

    /** Refuses a grade that is not one of the sheet's grades. */
    @Transactional(readOnly = true)
    public void requireGrade(String sheetId, String grade) {
        if (!isGrade(sheetId, grade)) {
            throw new InvalidGradeException("Not a grade of sheet " + sheetId + ": " + grade);
        }
    }

    /** Add a grade to the sheet: a code (trimmed) of one to three capital letters that is not yet one
     *  of its grades; anything else is refused. */
    @Transactional
    public String add(String sheetId, String user, String grade) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        String g = grade == null ? "" : grade.trim();
        if (!g.matches(CODE)) {
            throw new InvalidGradeException("Not a code of one to three capital letters: " + grade);
        }
        if (isGrade(sheetId, g)) {
            throw new InvalidGradeException("Grade " + g + " is already a grade");
        }
        try {
            added.saveAndFlush(new SheetGrade(sheetId, g));
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidGradeException("Grade " + g + " is already a grade");
        }
        audit.change("GRADE_ADDED", sheetId, user, "grade=" + g);
        return g;
    }

    /** The sheet's retired grades, by code. */
    @Transactional(readOnly = true)
    public List<String> retired(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return retired.findBySheetIdOrderByGradeAsc(sheetId).stream().map(RetiredGrade::getGrade).toList();
    }

    @Transactional(readOnly = true)
    public boolean isRetired(String sheetId, String grade) {
        return grade != null && retired.existsBySheetIdAndGrade(sheetId, grade);
    }

    /** Refuses a grade chosen for a person that is not one of the sheet's grades, or is retired. */
    @Transactional(readOnly = true)
    public void requireChoosable(String sheetId, String grade) {
        requireGrade(sheetId, grade);
        if (isRetired(sheetId, grade)) {
            throw new GradeRetiredException(sheetId, grade);
        }
    }

    /** The given default grade, or A when it is retired. */
    @Transactional(readOnly = true)
    public String choosableDefault(String sheetId, String defaultGrade) {
        return isRetired(sheetId, defaultGrade) ? AccessService.DEFAULT_GRADE : defaultGrade;
    }

    /** Retire a grade; one not of the sheet's grades, or already retired, is refused. */
    @Transactional
    public String retire(String sheetId, String user, String grade) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        String g = grade == null ? "" : grade.trim().toUpperCase();
        if (!isGrade(sheetId, g)) {
            throw new InvalidGradeRetirementException("Not a grade of the sheet: " + grade);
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
