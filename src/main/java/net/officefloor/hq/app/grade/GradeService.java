package net.officefloor.hq.app.grade;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's grades (A, B and C, then any added) and which of them are retired. A retired grade may not be chosen
 * for a new person or in an edit (see {@link #requireChoosable}); people already on it keep it.
 */
@Service
public class GradeService {

    /** The grades every sheet starts with, in order. */
    public static final List<String> GRADES = Sheet.BASE_GRADES;

    /** What an added grade's code must be: one to three capital letters. */
    private static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("[A-Z]{1,3}");

    /** A grade and whether it is retired. */
    public record GradeState(String grade, boolean retired) {}

    private final SheetService sheets;
    private final Audit audit;

    public GradeService(SheetService sheets, Audit audit) {
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<GradeState> list(String sheetId) {
        Sheet sheet = sheets.get(sheetId);
        return sheet.gradeList().stream().map(g -> new GradeState(g, sheet.isGradeRetired(g))).toList();
    }

    /**
     * Adds a grade: a code of one to three capital letters (surrounding spaces ignored) not yet one of
     * the sheet's grades; anything else is refused (400 not a code, 409 already a grade).
     */
    @Transactional
    public GradeState add(String sheetId, String user, String grade) {
        sheets.lock(sheetId);
        Sheet sheet = sheets.get(sheetId);
        String g = grade == null ? "" : grade.strip();
        if (!CODE.matcher(g).matches()) {
            throw new UnknownGradeException("A grade is one to three capital letters: " + g);
        }
        if (sheet.hasGrade(g)) {
            throw new DuplicateGradeException("Grade " + g + " is already a grade");
        }
        sheet.addGrade(g);
        audit.recordOnCommit("GRADE_ADDED sheet=" + sheetId + " by=" + user.strip() + " grade=" + g);
        return new GradeState(g, false);
    }

    /** Refuses (400) a grade that is not one of the sheet's grades. */
    @Transactional(readOnly = true)
    public void requireKnown(String sheetId, String grade) {
        if (!sheets.get(sheetId).hasGrade(grade)) {
            throw new UnknownGradeException("No grade " + grade);
        }
    }

    /** Retires a grade; an unknown grade (400) or one already retired (409) is refused. */
    @Transactional
    public GradeState retire(String sheetId, String user, String grade) {
        sheets.lock(sheetId);
        Sheet sheet = sheets.get(sheetId);
        String g = grade == null ? "" : grade.strip();
        if (!sheet.hasGrade(g)) {
            throw new UnknownGradeException("No grade " + g);
        }
        if (sheet.isGradeRetired(g)) {
            throw new RetiredGradeException("Grade " + g + " is already retired");
        }
        sheet.retireGrade(g);
        audit.recordOnCommit("GRADE_RETIRED sheet=" + sheetId + " by=" + user.strip() + " grade=" + g);
        return new GradeState(g, true);
    }

    /** Refuses (409) a retired grade being chosen. */
    @Transactional(readOnly = true)
    public void requireChoosable(String sheetId, String grade) {
        if (sheets.get(sheetId).isGradeRetired(grade)) {
            throw new RetiredGradeException("Grade " + grade + " is retired");
        }
    }
}
