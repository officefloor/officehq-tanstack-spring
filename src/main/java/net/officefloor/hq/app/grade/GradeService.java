package net.officefloor.hq.app.grade;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's grades (A, B and C) and which of them are retired. A retired grade may not be chosen
 * for a new person or in an edit (see {@link #requireChoosable}); people already on it keep it.
 */
@Service
public class GradeService {

    /** Every grade, in order. */
    public static final List<String> GRADES = List.of("A", "B", "C");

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
        return GRADES.stream().map(g -> new GradeState(g, sheet.isGradeRetired(g))).toList();
    }

    /** Retires a grade; an unknown grade (400) or one already retired (409) is refused. */
    @Transactional
    public GradeState retire(String sheetId, String user, String grade) {
        sheets.lock(sheetId);
        Sheet sheet = sheets.get(sheetId);
        String g = grade == null ? "" : grade.strip();
        if (!GRADES.contains(g)) {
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
